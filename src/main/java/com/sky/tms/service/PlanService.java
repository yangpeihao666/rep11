package com.sky.tms.service;

import com.sky.tms.common.BizException;
import com.sky.tms.common.CurrentUser;
import com.sky.tms.common.R;
import com.sky.tms.common.ScopeGuard;
import com.sky.tms.config.TmsProperties;
import com.sky.tms.domain.LoadingPlanner;
import com.sky.tms.domain.RouteOptimizer;
import com.sky.tms.domain.StateMachine;
import com.sky.tms.domain.TempZone;
import com.sky.tms.mapper.TmsMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * 配送计划：生成（多车分配+最近邻/2-opt 路径优化+容量/温区/时间窗/司机工时校验）、
 * 手工改序换车、发布、配载清单、装车确认、发车登记。
 * 生成口径：当日 PENDING 配送单按车逐辆贪心装载——每辆车从中心出发反复挑
 * 「最近且装得下（容量/温区）且优化后时间窗与工时可行」的门店，装满换下一辆；
 * 排不下的单留在 PENDING 并在结果 unassignedOrderIds 明示，不静默丢单。
 * 司机逐辆轮派可用司机（驾照未过期），一司机当日一趟。
 */
@Service
public class PlanService {
    private final TmsMapper mapper;
    private final TmsProperties properties;
    private final OutboxService outbox;
    public PlanService(TmsMapper mapper, TmsProperties properties, OutboxService outbox) {
        this.mapper = mapper; this.properties = properties; this.outbox = outbox;
    }

    /** 计划列表（可按 date/status 过滤），每项带 stops 明细。 */
    public List<Map<String, Object>> list(String date, String status) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> p : mapper.listPlan()) {
            if (date != null && !date.equals(R.str(p, "deliveryDate"))) continue;
            if (status != null && !status.equals(R.str(p, "status"))) continue;
            out.add(planView(p));
        }
        return out;
    }

    public Map<String, Object> planView(Map<String, Object> plan) {
        Map<String, Object> v = new LinkedHashMap<>(plan);
        Map<String, Object> vehicle = R.lng(plan, "vehicleId") == null ? null
                : mapper.vehicleById(R.lng(plan, "vehicleId"));
        Map<String, Object> driver = R.lng(plan, "driverId") == null ? null
                : mapper.driverById(R.lng(plan, "driverId"));
        v.put("plateNo", vehicle == null ? null : R.str(vehicle, "plateNo"));
        v.put("driverName", driver == null ? null : R.str(driver, "name"));
        List<Map<String, Object>> stops = new ArrayList<>();
        for (Map<String, Object> s : ServiceSupport.stopsOf(mapper, R.lng(plan, "id"))) {
            stops.add(stopView(s));
        }
        v.put("stops", stops);
        return v;
    }

    /** 停靠点视图：补门店名/时间窗/配送单量，司机任务与计划明细共用。 */
    public Map<String, Object> stopView(Map<String, Object> stop) {
        Map<String, Object> v = new LinkedHashMap<>(stop);
        Map<String, Object> store = ServiceSupport.storeByCode(mapper, R.str(stop, "storeCode"));
        if (store != null) {
            v.put("storeName", R.str(store, "name"));
            v.put("address", R.str(store, "address"));
            v.put("windowStart", R.str(store, "windowStart"));
            v.put("windowEnd", R.str(store, "windowEnd"));
        }
        Map<String, Object> order = R.lng(stop, "orderId") == null ? null
                : mapper.deliveryOrderById(R.lng(stop, "orderId"));
        if (order != null) {
            v.put("orderNo", R.str(order, "orderNo"));
            v.put("totalQty", R.int0(order, "totalQty"));
            v.put("totalWeightKg", R.bd0(order, "totalWeightKg"));
            v.put("zones", R.str(order, "zones"));
        }
        Map<String, Object> plan = mapper.planById(R.lng(stop, "planId"));
        if (plan != null) {
            v.put("planNo", R.str(plan, "planNo"));
            v.put("planStatus", R.str(plan, "status"));
            v.put("deliveryDate", R.str(plan, "deliveryDate"));
            v.put("driverId", R.lng(plan, "driverId"));
            v.put("vehicleId", R.lng(plan, "vehicleId"));
        }
        return v;
    }

    Map<String, Object> requirePlan(long planId) {
        Map<String, Object> plan = mapper.planById(planId);
        if (plan == null) throw new BizException("配送计划不存在：" + planId);
        return plan;
    }

    /** 生成当日计划：{date}（缺省今天）。返回 {date, plans:[...], unassignedOrderIds:[...]}。 */
    @Transactional
    public Map<String, Object> generate(Map<String, Object> body) {
        String date = body == null ? null : R.str(body, "date");
        if (date == null) date = LocalDate.now().toString();
        ServiceSupport.parseDate(date, "配送日期");

        List<Map<String, Object>> pending = new ArrayList<>();
        for (Map<String, Object> o : mapper.listDeliveryOrder()) {
            // 待排预排单与待装车单（集货/发货已到）都可排计划
            if (date.equals(R.str(o, "deliveryDate"))
                    && ("PENDING".equals(R.str(o, "status"))
                        || "READY_TO_LOAD".equals(R.str(o, "status")))) {
                pending.add(o);
            }
        }
        if (pending.isEmpty()) {
            throw new BizException(date + " 无待排/待装车配送单，无法生成计划");
        }
        String centerCode = R.str(pending.get(0), "centerCode");
        Map<String, Object> center = ServiceSupport.centerByCode(mapper, centerCode);
        if (center == null) throw new BizException("配送中心不存在：" + centerCode);
        double depotLat = R.bd0(center, "lat").doubleValue();
        double depotLng = R.bd0(center, "lng").doubleValue();
        int departMin = RouteOptimizer.toMinutes(properties.getRoute().getDepartTime());
        double speed = properties.getRoute().getAvgSpeedKmh();
        int maxMinutes = properties.getRoute().getMaxDriverMinutes();

        // 可用车辆按载重降序（大车先装冷冻大单），可用司机驾照未过期
        List<Map<String, Object>> vehicles = new ArrayList<>();
        for (Map<String, Object> v : mapper.listVehicle()) {
            if ("AVAILABLE".equals(R.str(v, "status"))
                    && !expired(R.str(v, "inspectionExpiry"), date)
                    && !expired(R.str(v, "insuranceExpiry"), date)) {
                vehicles.add(v);
            }
        }
        vehicles.sort((a, b) -> R.bd0(b, "capacityKg").compareTo(R.bd0(a, "capacityKg")));
        List<Map<String, Object>> drivers = new ArrayList<>();
        for (Map<String, Object> d : mapper.listDriver()) {
            if ("AVAILABLE".equals(R.str(d, "status")) && !expired(R.str(d, "licenseExpiry"), date)) {
                drivers.add(d);
            }
        }
        // 当日已被占用的车辆/司机（已有非取消计划）不再重复分配
        Set<Long> usedVehicles = new HashSet<>(), usedDrivers = new HashSet<>();
        for (Map<String, Object> p : mapper.listPlan()) {
            if (date.equals(R.str(p, "deliveryDate")) && !"CANCELLED".equals(R.str(p, "status"))) {
                if (R.lng(p, "vehicleId") != null) usedVehicles.add(R.lng(p, "vehicleId"));
                if (R.lng(p, "driverId") != null) usedDrivers.add(R.lng(p, "driverId"));
            }
        }
        vehicles.removeIf(v -> usedVehicles.contains(R.lng(v, "id")));
        drivers.removeIf(d -> usedDrivers.contains(R.lng(d, "id")));

        // 受限优先：可选车辆越少的单越先装（如冷冻单只有冷冻车能装），
        // 否则大车先被常温小单填满，冷冻大单最后无车可装。
        Map<Long, Integer> eligibleCount = new HashMap<>();
        for (Map<String, Object> o : pending) {
            int n = 0;
            for (Map<String, Object> v : vehicles) {
                if (TempZone.coveredBy(R.str(o, "zones"), R.str(v, "zones"))
                        && R.bd0(o, "totalWeightKg").compareTo(R.bd0(v, "capacityKg")) <= 0) {
                    n++;
                }
            }
            eligibleCount.put(R.lng(o, "id"), n);
        }

        List<Map<String, Object>> remaining = new ArrayList<>(pending);
        List<Map<String, Object>> createdPlans = new ArrayList<>();
        int driverIdx = 0;
        for (Map<String, Object> vehicle : vehicles) {
            if (remaining.isEmpty() || driverIdx >= drivers.size()) break;
            double capKg = R.bd0(vehicle, "capacityKg").doubleValue();
            double capVol = R.bd0(vehicle, "capacityVolume").doubleValue();
            String vehicleZones = R.str(vehicle, "zones");

            // 贪心装载：反复挑最近且可行（容量/温区/时间窗/工时）的待排单
            List<Map<String, Object>> chosen = new ArrayList<>();
            while (true) {
                Map<String, Object> best = null;
                double bestDist = Double.MAX_VALUE;
                int bestEligible = Integer.MAX_VALUE;
                double curLat = depotLat, curLng = depotLng;
                if (!chosen.isEmpty()) {
                    Map<String, Object> lastStore = ServiceSupport.storeByCode(mapper,
                            R.str(chosen.get(chosen.size() - 1), "storeCode"));
                    curLat = R.bd0(lastStore, "lat").doubleValue();
                    curLng = R.bd0(lastStore, "lng").doubleValue();
                }
                for (Map<String, Object> o : remaining) {
                    if (!TempZone.coveredBy(R.str(o, "zones"), vehicleZones)) continue;
                    List<Map<String, Object>> trial = new ArrayList<>(chosen);
                    trial.add(o);
                    List<RouteOptimizer.Stop> stops = toStops(trial);
                    if (!RouteOptimizer.capacityOk(stops, capKg, capVol)) continue;
                    List<RouteOptimizer.Stop> optimized =
                            RouteOptimizer.optimize(depotLat, depotLng, stops);
                    RouteOptimizer.Evaluation ev = RouteOptimizer.evaluate(
                            depotLat, depotLng, optimized, departMin, speed);
                    if (!ev.feasible(maxMinutes)) continue;
                    Map<String, Object> store = ServiceSupport.storeByCode(mapper, R.str(o, "storeCode"));
                    double d = RouteOptimizer.distanceKm(curLat, curLng,
                            R.bd0(store, "lat").doubleValue(), R.bd0(store, "lng").doubleValue());
                    int eligible = eligibleCount.getOrDefault(R.lng(o, "id"), 99);
                    if (eligible < bestEligible
                            || (eligible == bestEligible && d < bestDist)) {
                        bestEligible = eligible; bestDist = d; best = o;
                    }
                }
                if (best == null) break;
                chosen.add(best);
                remaining.remove(best);
            }
            if (chosen.isEmpty()) continue;

            Map<String, Object> driver = drivers.get(driverIdx++);
            createdPlans.add(createPlan(date, centerCode, vehicle, driver, chosen,
                    depotLat, depotLng, departMin, speed));
        }

        List<Object> unassigned = new ArrayList<>();
        for (Map<String, Object> o : remaining) unassigned.add(R.lng(o, "id"));
        return R.of("date", date, "plans", createdPlans, "unassignedOrderIds", unassigned);
    }

    private boolean expired(String expiryDate, String date) {
        return expiryDate != null && expiryDate.compareTo(date) < 0;
    }

    /** 配送单 -> 路径优化停靠点（门店坐标/时间窗/卸货时长）。 */
    List<RouteOptimizer.Stop> toStops(List<Map<String, Object>> orders) {
        List<RouteOptimizer.Stop> stops = new ArrayList<>();
        for (Map<String, Object> o : orders) {
            Map<String, Object> store = ServiceSupport.storeByCode(mapper, R.str(o, "storeCode"));
            if (store == null) throw new BizException("门店配送点不存在：" + R.str(o, "storeCode"));
            stops.add(new RouteOptimizer.Stop(R.str(o, "storeCode"),
                    R.bd0(store, "lat").doubleValue(), R.bd0(store, "lng").doubleValue(),
                    RouteOptimizer.toMinutes(R.str(store, "windowStart")),
                    RouteOptimizer.toMinutes(R.str(store, "windowEnd")),
                    R.int0(store, "unloadMinutes"),
                    R.bd0(o, "totalWeightKg").doubleValue(),
                    R.bd0(o, "totalVolume").doubleValue()));
        }
        return stops;
    }

    /** 落计划 + 停靠点，配送单 PENDING->PLANNED。orders 顺序经优化后为配送顺序。 */
    private Map<String, Object> createPlan(String date, String centerCode,
                                           Map<String, Object> vehicle, Map<String, Object> driver,
                                           List<Map<String, Object>> orders,
                                           double depotLat, double depotLng,
                                           int departMin, double speed) {
        List<RouteOptimizer.Stop> optimized = RouteOptimizer.optimize(depotLat, depotLng, toStops(orders));
        RouteOptimizer.Evaluation ev = RouteOptimizer.evaluate(depotLat, depotLng, optimized, departMin, speed);
        Map<String, Map<String, Object>> orderByStore = new HashMap<>();
        for (Map<String, Object> o : orders) orderByStore.put(R.str(o, "storeCode"), o);

        double totalWeight = 0, totalVolume = 0;
        for (Map<String, Object> o : orders) {
            totalWeight += R.bd0(o, "totalWeightKg").doubleValue();
            totalVolume += R.bd0(o, "totalVolume").doubleValue();
        }
        long planId = mapper.nextId();
        double capKg = R.bd0(vehicle, "capacityKg").doubleValue();
        Map<String, Object> plan = R.of("id", planId,
                "planNo", "PLN-" + date + "-" + planId,
                "deliveryDate", date, "centerCode", centerCode,
                "vehicleId", R.lng(vehicle, "id"), "driverId", R.lng(driver, "id"),
                "status", "DRAFT",
                "totalDistanceKm", ServiceSupport.bd2(ev.totalDistanceKm),
                "totalWeightKg", ServiceSupport.bd2(totalWeight),
                "totalVolume", ServiceSupport.bd2(totalVolume),
                "loadRate", capKg > 0 ? ServiceSupport.bd2(totalWeight / capKg) : BigDecimal.ZERO,
                "departTime", properties.getRoute().getDepartTime(),
                "sealNo", null, "departedAt", null, "completedAt", null,
                "createdAt", ServiceSupport.nowTs());
        mapper.insertPlan(plan);
        writeStops(planId, optimized, ev, orderByStore);
        for (Map<String, Object> o : orders) {
            Map<String, Object> upd = new LinkedHashMap<>(o);
            StateMachine.requireOrder(R.str(o, "status"), "PLANNED");
            upd.put("status", "PLANNED");
            mapper.updateDeliveryOrder(upd);
        }
        return planView(mapper.planById(planId));
    }

    private void writeStops(long planId, List<RouteOptimizer.Stop> stops,
                            RouteOptimizer.Evaluation ev,
                            Map<String, Map<String, Object>> orderByStore) {
        for (int i = 0; i < stops.size(); i++) {
            RouteOptimizer.Stop s = stops.get(i);
            Map<String, Object> order = orderByStore.get(s.storeCode);
            mapper.insertPlanStop(R.of("id", mapper.nextId(), "planId", planId,
                    "orderId", order == null ? null : R.lng(order, "id"),
                    "storeCode", s.storeCode, "seq", i + 1,
                    "eta", RouteOptimizer.toHhmm(ev.etaMinutes.get(i)),
                    "distanceFromPrevKm", ServiceSupport.bd2(ev.legDistanceKm.get(i)),
                    "status", "PENDING", "arrivedAt", null, "signedAt", null,
                    "receivedQty", 0, "damagedQty", 0, "rejectedQty", 0,
                    "signer", null, "exceptionType", null, "exceptionNote", null));
        }
    }

    /**
     * 手工调整（仅 DRAFT）：{vehicleId?, driverId?, storeOrder:[storeCode]}。
     * storeOrder 须为计划内门店的完整排列；换车校验容量/温区；调整后重算 ETA/里程，
     * 时间窗晚到或工时超限直接拦截（不落库），调度改对了再提交。
     */
    @Transactional
    public Map<String, Object> adjust(long planId, Map<String, Object> body) {
        Map<String, Object> plan = requirePlan(planId);
        if (!"DRAFT".equals(R.str(plan, "status"))) {
            throw new BizException("仅草稿（DRAFT）计划可调整，当前状态：" + R.str(plan, "status"));
        }
        List<Map<String, Object>> stops = ServiceSupport.stopsOf(mapper, planId);
        List<Map<String, Object>> orders = new ArrayList<>();
        for (Map<String, Object> s : stops) {
            orders.add(mapper.deliveryOrderById(R.lng(s, "orderId")));
        }

        // 改序：storeOrder 为门店编码排列
        Object storeOrderObj = body == null ? null : body.get("storeOrder");
        if (storeOrderObj instanceof List) {
            List<?> storeOrder = (List<?>) storeOrderObj;
            if (storeOrder.size() != orders.size()) {
                throw new BizException("storeOrder 须包含计划内全部 " + orders.size() + " 个门店");
            }
            Map<String, Map<String, Object>> byStore = new HashMap<>();
            for (Map<String, Object> o : orders) byStore.put(R.str(o, "storeCode"), o);
            List<Map<String, Object>> reordered = new ArrayList<>();
            for (Object code : storeOrder) {
                Map<String, Object> o = byStore.remove(String.valueOf(code));
                if (o == null) throw new BizException("storeOrder 含计划外或重复门店：" + code);
                reordered.add(o);
            }
            orders = reordered;
        }

        // 换车/换司机
        Map<String, Object> updPlan = new LinkedHashMap<>(plan);
        Long vehicleId = R.lng(body, "vehicleId");
        if (vehicleId != null) {
            Map<String, Object> vehicle = mapper.vehicleById(vehicleId);
            if (vehicle == null) throw new BizException("车辆不存在：" + vehicleId);
            updPlan.put("vehicleId", vehicleId);
        }
        Long driverId = R.lng(body, "driverId");
        if (driverId != null) {
            if (mapper.driverById(driverId) == null) throw new BizException("司机不存在：" + driverId);
            updPlan.put("driverId", driverId);
        }
        Map<String, Object> vehicle = mapper.vehicleById(R.lng(updPlan, "vehicleId"));

        // 校验：容量/温区/时间窗/工时（按调整后顺序评估，不再自动优化，尊重手工序）
        List<RouteOptimizer.Stop> routeStops = toStops(orders);
        double capKg = R.bd0(vehicle, "capacityKg").doubleValue();
        double capVol = R.bd0(vehicle, "capacityVolume").doubleValue();
        if (!RouteOptimizer.capacityOk(routeStops, capKg, capVol)) {
            throw new BizException("超载：计划载重/容积超过车辆 " + R.str(vehicle, "plateNo") + " 上限");
        }
        for (Map<String, Object> o : orders) {
            if (!TempZone.coveredBy(R.str(o, "zones"), R.str(vehicle, "zones"))) {
                throw new BizException("温区不匹配：门店 " + R.str(o, "storeCode")
                        + " 需要 " + R.str(o, "zones") + "，车辆仅支持 " + R.str(vehicle, "zones"));
            }
        }
        Map<String, Object> center = ServiceSupport.centerByCode(mapper, R.str(plan, "centerCode"));
        double depotLat = R.bd0(center, "lat").doubleValue();
        double depotLng = R.bd0(center, "lng").doubleValue();
        int departMin = RouteOptimizer.toMinutes(R.str(plan, "departTime"));
        RouteOptimizer.Evaluation ev = RouteOptimizer.evaluate(depotLat, depotLng, routeStops,
                departMin, properties.getRoute().getAvgSpeedKmh());
        if (ev.lateCount > 0) {
            throw new BizException("调整后有 " + ev.lateCount + " 个门店将晚于收货时间窗，请改序或换车");
        }
        if (ev.totalMinutes > properties.getRoute().getMaxDriverMinutes()) {
            throw new BizException("调整后司机工时 " + ev.totalMinutes + " 分钟超过上限 "
                    + properties.getRoute().getMaxDriverMinutes() + " 分钟");
        }

        // 落库：更新计划汇总 + 重写停靠点顺序/ETA
        double totalWeight = 0;
        for (Map<String, Object> o : orders) totalWeight += R.bd0(o, "totalWeightKg").doubleValue();
        updPlan.put("totalDistanceKm", ServiceSupport.bd2(ev.totalDistanceKm));
        updPlan.put("loadRate", capKg > 0 ? ServiceSupport.bd2(totalWeight / capKg) : BigDecimal.ZERO);
        mapper.updatePlan(updPlan);
        Map<String, Map<String, Object>> stopByStore = new HashMap<>();
        for (Map<String, Object> s : stops) stopByStore.put(R.str(s, "storeCode"), s);
        for (int i = 0; i < orders.size(); i++) {
            Map<String, Object> s = new LinkedHashMap<>(
                    stopByStore.get(R.str(orders.get(i), "storeCode")));
            s.put("seq", i + 1);
            s.put("eta", RouteOptimizer.toHhmm(ev.etaMinutes.get(i)));
            s.put("distanceFromPrevKm", ServiceSupport.bd2(ev.legDistanceKm.get(i)));
            mapper.updatePlanStop(s);
        }
        return planView(mapper.planById(planId));
    }

    /** 发布计划：DRAFT->PUBLISHED，司机任务自此可见。 */
    @Transactional
    public Map<String, Object> publish(long planId) {
        Map<String, Object> plan = requirePlan(planId);
        StateMachine.requirePlan(R.str(plan, "status"), "PUBLISHED");
        if (ServiceSupport.stopsOf(mapper, planId).isEmpty()) {
            throw new BizException("计划无停靠点，不能发布");
        }
        Map<String, Object> upd = new LinkedHashMap<>(plan);
        upd.put("status", "PUBLISHED");
        mapper.updatePlan(upd);
        return planView(mapper.planById(planId));
    }

    /**
     * 配载清单：装车顺序为配送逆序（后送先装），带温区分区与超载校验结果。
     * 返回 {planId, planNo, status, loadOrder:[{loadSeq,seq,storeCode,storeName,zones,weightKg,volume}],
     *       totalWeightKg,totalVolume,capacityKg,capacityVolume,loadRate,overloaded,zoneMismatchStores,ok}
     */
    public Map<String, Object> loadingList(long planId) {
        Map<String, Object> plan = requirePlan(planId);
        ScopeGuard.requirePlanVisible(CurrentUser.get(), plan);
        Map<String, Object> vehicle = mapper.vehicleById(R.lng(plan, "vehicleId"));
        List<Map<String, Object>> stops = ServiceSupport.stopsOf(mapper, planId);
        List<LoadingPlanner.Item> items = new ArrayList<>();
        Map<String, Map<String, Object>> orderByStore = new HashMap<>();
        for (Map<String, Object> s : stops) {
            Map<String, Object> o = mapper.deliveryOrderById(R.lng(s, "orderId"));
            orderByStore.put(R.str(s, "storeCode"), o);
            items.add(new LoadingPlanner.Item(R.str(s, "storeCode"), R.int0(s, "seq"),
                    R.bd0(o, "totalWeightKg").doubleValue(),
                    R.bd0(o, "totalVolume").doubleValue(), R.str(o, "zones")));
        }
        LoadingPlanner.Result r = LoadingPlanner.plan(items,
                R.bd0(vehicle, "capacityKg").doubleValue(),
                R.bd0(vehicle, "capacityVolume").doubleValue(), R.str(vehicle, "zones"));
        List<Map<String, Object>> loadOrder = new ArrayList<>();
        int loadSeq = 1;
        for (LoadingPlanner.Item it : r.loadOrder) {
            Map<String, Object> store = ServiceSupport.storeByCode(mapper, it.storeCode);
            loadOrder.add(R.of("loadSeq", loadSeq++, "seq", it.seq, "storeCode", it.storeCode,
                    "storeName", store == null ? null : R.str(store, "name"),
                    "zones", it.zonesCsv, "weightKg", ServiceSupport.bd2(it.weightKg),
                    "volume", ServiceSupport.bd2(it.volume),
                    "hint", it.seq == stops.size() ? "最先装车（最后配送，靠车厢深处）"
                            : it.seq == 1 ? "最后装车（最先配送，靠车门）" : "按逆序装车"));
        }
        return R.of("planId", planId, "planNo", R.str(plan, "planNo"),
                "status", R.str(plan, "status"), "plateNo", R.str(vehicle, "plateNo"),
                "vehicleZones", R.str(vehicle, "zones"), "loadOrder", loadOrder,
                "totalWeightKg", ServiceSupport.bd2(r.totalWeightKg),
                "totalVolume", ServiceSupport.bd2(r.totalVolume),
                "capacityKg", R.bd0(vehicle, "capacityKg"),
                "capacityVolume", R.bd0(vehicle, "capacityVolume"),
                "loadRate", ServiceSupport.bd2(r.loadRate),
                "overloaded", r.overloaded, "zoneMismatchStores", r.zoneMismatchStores,
                "ok", r.ok());
    }

    /** 装车确认：PUBLISHED/LOADING->LOADED，超载或温区分区不匹配拦截。 */
    @Transactional
    public Map<String, Object> loadConfirm(long planId) {
        Map<String, Object> plan = requirePlan(planId);
        StateMachine.requirePlan(R.str(plan, "status"), "LOADED");
        Map<String, Object> loading = loadingList(planId);
        if (Boolean.TRUE.equals(loading.get("overloaded"))) {
            throw new BizException("超载拦截：总载重 " + loading.get("totalWeightKg")
                    + "kg / 容积 " + loading.get("totalVolume") + "m3 超过车辆上限，不能装车确认");
        }
        @SuppressWarnings("unchecked")
        List<String> mismatch = (List<String>) loading.get("zoneMismatchStores");
        if (!mismatch.isEmpty()) {
            throw new BizException("温区分区校验失败：门店 " + mismatch + " 的温区需求车辆无对应舱位");
        }
        Map<String, Object> upd = new LinkedHashMap<>(plan);
        upd.put("status", "LOADED");
        mapper.updatePlan(upd);
        return planView(mapper.planById(planId));
    }

    /** 发车登记：LOADED->DEPARTED，封签号必填，配送单转在途，发 DELIVERY_DEPARTED 事件。 */
    @Transactional
    public Map<String, Object> depart(long planId, Map<String, Object> body) {
        Map<String, Object> plan = requirePlan(planId);
        StateMachine.requirePlan(R.str(plan, "status"), "DEPARTED");
        String sealNo = R.requireText(body, "sealNo", "封签号");
        Map<String, Object> upd = new LinkedHashMap<>(plan);
        upd.put("status", "DEPARTED");
        upd.put("sealNo", sealNo);
        upd.put("departedAt", ServiceSupport.nowTs());
        mapper.updatePlan(upd);
        for (Map<String, Object> s : ServiceSupport.stopsOf(mapper, planId)) {
            Map<String, Object> o = mapper.deliveryOrderById(R.lng(s, "orderId"));
            if (o != null && "PLANNED".equals(R.str(o, "status"))) {
                Map<String, Object> ou = new LinkedHashMap<>(o);
                StateMachine.requireOrder("PLANNED", "IN_TRANSIT");
                ou.put("status", "IN_TRANSIT");
                mapper.updateDeliveryOrder(ou);
            }
        }
        outbox.publish("DELIVERY_DEPARTED", String.valueOf(planId), R.of(
                "planId", planId, "planNo", R.str(plan, "planNo"),
                "deliveryDate", R.str(plan, "deliveryDate"), "sealNo", sealNo,
                "vehicleId", R.lng(plan, "vehicleId"), "driverId", R.lng(plan, "driverId"),
                "storeCodes", storeCodesOf(planId)));
        return planView(mapper.planById(planId));
    }

    List<String> storeCodesOf(long planId) {
        List<String> codes = new ArrayList<>();
        for (Map<String, Object> s : ServiceSupport.stopsOf(mapper, planId)) {
            codes.add(R.str(s, "storeCode"));
        }
        return codes;
    }
}
