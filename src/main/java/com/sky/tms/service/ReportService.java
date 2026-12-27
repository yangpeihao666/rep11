package com.sky.tms.service;

import com.sky.tms.common.BizException;
import com.sky.tms.common.R;
import com.sky.tms.config.TmsProperties;
import com.sky.tms.domain.CostCalculator;
import com.sky.tms.domain.RouteOptimizer;
import com.sky.tms.domain.StateMachine;
import com.sky.tms.mapper.TmsMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/**
 * 成本绩效：单趟成本关闭（里程油耗/高速/司机工时，按门店载重分摊）与报表汇总。
 * DELIVERY_COST_CLOSED 按门店拆条发财务：每条 payload 带 contractVersion/
 * storeCode/month/totalDeliveryCost（金额字符串）/deliveryCount/costCloseNo
 * （结算单=计划号，财务按门店+结算单记账，同月多趟不互挡），
 * aggregateId=月份+门店（yyyy-MM:storeCode），aggregateVersion 按聚合递增
 * （多趟累加语义，不带 correctionOf，财务不红冲）；eventId 确定性
 * DELIVERY_COST_CLOSED-{planId}-{storeCode}。
 * 成本关闭幂等：已关闭计划重复调用返回既有成本，不重复落分摊、不重复发事件。
 */
@Service
public class ReportService {
    private final TmsMapper mapper;
    private final TmsProperties properties;
    private final OutboxService outbox;
    public ReportService(TmsMapper mapper, TmsProperties properties, OutboxService outbox) {
        this.mapper = mapper; this.properties = properties; this.outbox = outbox;
    }

    /** 成本关闭：计划须 COMPLETED（或已 COST_CLOSED 幂等返回）。 */
    @Transactional
    public Map<String, Object> closeCost(long planId) {
        Map<String, Object> plan = mapper.planById(planId);
        if (plan == null) throw new BizException("配送计划不存在：" + planId);
        if ("COST_CLOSED".equals(R.str(plan, "status"))) {
            return costView(planId); // 幂等：不重复计算/发事件
        }
        StateMachine.requirePlan(R.str(plan, "status"), "COST_CLOSED");

        List<Map<String, Object>> stops = ServiceSupport.stopsOf(mapper, planId);
        // 司机工时：发车->完成实际时长；缺时间戳时按线路评估时长兜底
        int driverMinutes = actualMinutes(plan);
        if (driverMinutes <= 0) driverMinutes = estimatedMinutes(plan, stops);
        CostCalculator.Cost cost = CostCalculator.calculate(R.bd0(plan, "totalDistanceKm"),
                driverMinutes, properties.getCost().getFuelLitersPer100km(),
                properties.getCost().getFuelPricePerLiter(),
                properties.getCost().getTollPerKm(),
                properties.getCost().getDriverWagePerHour());

        long costId = mapper.nextId();
        mapper.insertCost(R.of("id", costId, "planId", planId,
                "distanceKm", cost.distanceKm, "fuelLiters", cost.fuelLiters,
                "fuelCost", cost.fuelCost, "tollCost", cost.tollCost,
                "driverHours", cost.driverHours, "driverCost", cost.driverCost,
                "totalCost", cost.totalCost, "status", "CLOSED",
                "closedAt", ServiceSupport.nowTs()));

        // 按门店载重占比分摊（合计严格等于总成本，见 CostCalculator.allocate）
        List<BigDecimal> weights = new ArrayList<>();
        for (Map<String, Object> s : stops) {
            Map<String, Object> o = mapper.deliveryOrderById(R.lng(s, "orderId"));
            weights.add(o == null ? BigDecimal.ZERO : R.bd0(o, "totalWeightKg"));
        }
        List<BigDecimal> amounts = CostCalculator.allocate(cost.totalCost, weights);
        BigDecimal weightSum = weights.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        List<Map<String, Object>> allocations = new ArrayList<>();
        for (int i = 0; i < stops.size(); i++) {
            BigDecimal ratio = weightSum.signum() == 0 ? BigDecimal.ZERO
                    : weights.get(i).divide(weightSum, 4, RoundingMode.HALF_UP);
            Map<String, Object> alloc = R.of("id", mapper.nextId(), "costId", costId,
                    "planId", planId, "storeCode", R.str(stops.get(i), "storeCode"),
                    "weightKg", weights.get(i), "ratio", ratio, "amount", amounts.get(i));
            mapper.insertCostAllocation(alloc);
            allocations.add(alloc);
        }

        Map<String, Object> upd = new LinkedHashMap<>(plan);
        upd.put("status", "COST_CLOSED");
        mapper.updatePlan(upd);

        // 按门店拆条：同店多停靠合并金额/单数，一店一条发财务
        String deliveryDate = R.str(plan, "deliveryDate");
        String month = deliveryDate != null && deliveryDate.length() >= 7
                ? deliveryDate.substring(0, 7) : java.time.YearMonth.now().toString();
        Map<String, BigDecimal> byStore = new TreeMap<>();
        Map<String, Integer> countByStore = new TreeMap<>();
        for (Map<String, Object> alloc : allocations) {
            String sc = R.str(alloc, "storeCode");
            byStore.merge(sc, R.bd0(alloc, "amount"), BigDecimal::add);
            countByStore.merge(sc, 1, Integer::sum);
        }
        for (Map.Entry<String, BigDecimal> en : byStore.entrySet()) {
            BigDecimal amount = en.getValue().setScale(2, RoundingMode.HALF_UP);
            if (amount.signum() <= 0) continue; // 零分摊不发（财务凭证金额不能为零）
            outbox.publish("DELIVERY_COST_CLOSED", month + ":" + en.getKey(), R.of(
                    "contractVersion", 1, "month", month, "storeCode", en.getKey(),
                    "totalDeliveryCost", amount.toPlainString(),
                    "deliveryCount", countByStore.get(en.getKey()),
                    "costCloseNo", R.str(plan, "planNo"),
                    "planId", planId, "planNo", R.str(plan, "planNo"),
                    "deliveryDate", deliveryDate, "currency", "CNY"),
                    "DELIVERY_COST_CLOSED-" + planId + "-" + en.getKey());
        }
        return costView(planId);
    }

    private int actualMinutes(Map<String, Object> plan) {
        String departed = R.str(plan, "departedAt");
        String completed = R.str(plan, "completedAt");
        if (departed == null || completed == null) return 0;
        try {
            java.time.LocalDateTime d = java.time.LocalDateTime.parse(departed, ServiceSupport.TS);
            java.time.LocalDateTime c = java.time.LocalDateTime.parse(completed, ServiceSupport.TS);
            long minutes = java.time.Duration.between(d, c).toMinutes();
            return minutes > 0 ? (int) minutes : 0;
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private int estimatedMinutes(Map<String, Object> plan, List<Map<String, Object>> stops) {
        Map<String, Object> center = ServiceSupport.centerByCode(mapper, R.str(plan, "centerCode"));
        if (center == null) return 60;
        List<RouteOptimizer.Stop> routeStops = new ArrayList<>();
        for (Map<String, Object> s : stops) {
            Map<String, Object> store = ServiceSupport.storeByCode(mapper, R.str(s, "storeCode"));
            Map<String, Object> o = mapper.deliveryOrderById(R.lng(s, "orderId"));
            routeStops.add(new RouteOptimizer.Stop(R.str(s, "storeCode"),
                    R.bd0(store, "lat").doubleValue(), R.bd0(store, "lng").doubleValue(),
                    RouteOptimizer.toMinutes(R.str(store, "windowStart")),
                    RouteOptimizer.toMinutes(R.str(store, "windowEnd")),
                    R.int0(store, "unloadMinutes"),
                    o == null ? 0 : R.bd0(o, "totalWeightKg").doubleValue(), 0));
        }
        return RouteOptimizer.evaluate(R.bd0(center, "lat").doubleValue(),
                R.bd0(center, "lng").doubleValue(), routeStops,
                RouteOptimizer.toMinutes(R.str(plan, "departTime")),
                properties.getRoute().getAvgSpeedKmh()).totalMinutes;
    }

    /** 成本视图：成本行 + 分摊明细。 */
    public Map<String, Object> costView(long planId) {
        Map<String, Object> cost = null;
        for (Map<String, Object> c : mapper.listCost()) {
            if (Objects.equals(planId, R.lng(c, "planId"))) cost = c;
        }
        if (cost == null) throw new BizException("计划尚未关闭成本：" + planId);
        List<Map<String, Object>> allocations = new ArrayList<>();
        for (Map<String, Object> a : mapper.listCostAllocation()) {
            if (Objects.equals(planId, R.lng(a, "planId"))) allocations.add(a);
        }
        Map<String, Object> v = new LinkedHashMap<>(cost);
        v.put("allocations", allocations);
        return v;
    }

    /**
     * 报表汇总（可按 date 过滤计划，缺省全部）：
     * {date, planCount, completedPlanCount, totalDistanceKm, totalCost,
     *  onTimeRate, damageRate, avgLoadRate, vehicleUtilization,
     *  signedStops, totalStops, tempAlarmCount, storeAllocations:[{storeCode,amount}], plans:[...]}
     * 准时率=到店时刻在时间窗内的已到店停靠占比；破损率=破损量/应收量；
     * 满载率=计划 loadRate 均值；车辆利用率=当日出车车辆/可用车辆总数。
     */
    public Map<String, Object> summary(String date) {
        List<Map<String, Object>> plans = new ArrayList<>();
        for (Map<String, Object> p : mapper.listPlan()) {
            if ("CANCELLED".equals(R.str(p, "status"))) continue;
            if (date != null && !date.equals(R.str(p, "deliveryDate"))) continue;
            plans.add(p);
        }
        BigDecimal totalDistance = BigDecimal.ZERO;
        BigDecimal loadRateSum = BigDecimal.ZERO;
        int completed = 0;
        Set<Long> usedVehicles = new HashSet<>();
        for (Map<String, Object> p : plans) {
            totalDistance = totalDistance.add(R.bd0(p, "totalDistanceKm"));
            loadRateSum = loadRateSum.add(R.bd0(p, "loadRate"));
            if ("COMPLETED".equals(R.str(p, "status")) || "COST_CLOSED".equals(R.str(p, "status"))) {
                completed++;
            }
            if (R.lng(p, "vehicleId") != null) usedVehicles.add(R.lng(p, "vehicleId"));
        }
        int totalVehicles = mapper.listVehicle().size();

        int arrivedStops = 0, onTimeStops = 0, signedStops = 0, totalStops = 0;
        long totalQty = 0, damagedQty = 0;
        Set<Long> planIds = new HashSet<>();
        for (Map<String, Object> p : plans) planIds.add(R.lng(p, "id"));
        for (Map<String, Object> s : mapper.listPlanStop()) {
            if (!planIds.contains(R.lng(s, "planId"))) continue;
            totalStops++;
            Map<String, Object> order = mapper.deliveryOrderById(R.lng(s, "orderId"));
            if (order != null) totalQty += R.int0(order, "totalQty");
            damagedQty += R.int0(s, "damagedQty");
            if (StateMachine.taskDone(R.str(s, "status"))) signedStops++;
            String arrivedAt = R.str(s, "arrivedAt");
            if (arrivedAt != null && arrivedAt.length() >= 16) {
                arrivedStops++;
                String hhmm = arrivedAt.substring(11, 16);
                Map<String, Object> store = ServiceSupport.storeByCode(mapper, R.str(s, "storeCode"));
                if (store != null && hhmm.compareTo(R.str(store, "windowStart")) >= 0
                        && hhmm.compareTo(R.str(store, "windowEnd")) <= 0) {
                    onTimeStops++;
                }
            }
        }

        BigDecimal totalCost = BigDecimal.ZERO;
        Map<String, BigDecimal> byStore = new TreeMap<>();
        for (Map<String, Object> c : mapper.listCost()) {
            if (planIds.contains(R.lng(c, "planId"))) {
                totalCost = totalCost.add(R.bd0(c, "totalCost"));
            }
        }
        for (Map<String, Object> a : mapper.listCostAllocation()) {
            if (!planIds.contains(R.lng(a, "planId"))) continue;
            byStore.merge(R.str(a, "storeCode"), R.bd0(a, "amount"), BigDecimal::add);
        }
        List<Map<String, Object>> storeAllocations = new ArrayList<>();
        for (Map.Entry<String, BigDecimal> e : byStore.entrySet()) {
            storeAllocations.add(R.of("storeCode", e.getKey(),
                    "amount", CostCalculator.money(e.getValue())));
        }

        int tempAlarms = 0;
        for (Map<String, Object> t : mapper.listTemperatureLog()) {
            if (R.int0(t, "alarm") == 1
                    && (date == null || planIds.contains(R.lng(t, "planId")))) tempAlarms++;
        }

        List<Map<String, Object>> planRows = new ArrayList<>();
        for (Map<String, Object> p : plans) {
            planRows.add(R.of("planId", R.lng(p, "id"), "planNo", R.str(p, "planNo"),
                    "deliveryDate", R.str(p, "deliveryDate"), "status", R.str(p, "status"),
                    "vehicleId", R.lng(p, "vehicleId"), "driverId", R.lng(p, "driverId"),
                    "totalDistanceKm", R.bd0(p, "totalDistanceKm"),
                    "loadRate", R.bd0(p, "loadRate")));
        }

        return R.of("date", date == null ? LocalDate.now().toString() : date,
                "planCount", plans.size(), "completedPlanCount", completed,
                "totalDistanceKm", CostCalculator.money(totalDistance),
                "totalCost", CostCalculator.money(totalCost),
                "onTimeRate", rate(onTimeStops, arrivedStops),
                "damageRate", rate(damagedQty, totalQty),
                "avgLoadRate", plans.isEmpty() ? BigDecimal.ZERO
                        : loadRateSum.divide(new BigDecimal(plans.size()), 4, RoundingMode.HALF_UP),
                "vehicleUtilization", rate(usedVehicles.size(), totalVehicles),
                "signedStops", signedStops, "totalStops", totalStops,
                "tempAlarmCount", tempAlarms,
                "storeAllocations", storeAllocations, "plans", planRows);
    }

    private BigDecimal rate(long numerator, long denominator) {
        if (denominator == 0) return BigDecimal.ZERO;
        return new BigDecimal(numerator).divide(new BigDecimal(denominator), 4, RoundingMode.HALF_UP);
    }
}
