package com.sky.tms.service;

import com.sky.tms.common.*;
import com.sky.tms.config.TmsProperties;
import com.sky.tms.domain.RouteOptimizer;
import com.sky.tms.domain.StateMachine;
import com.sky.tms.domain.TempZone;
import com.sky.tms.mapper.TmsMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * 在途签收：司机任务、到店打卡、POD 签收、冷链温度上报、异常上报改派、ETA 滚动。
 * 司机只能操作本人任务（ScopeGuard 后端强制）；调度/管理员可代操作全部。
 * 到店/签收/异常分别发 DELIVERY_ARRIVED / DELIVERY_SIGNED / DELIVERY_EXCEPTION 事件。
 */
@Service
public class TaskService {
    private final TmsMapper mapper;
    private final TmsProperties properties;
    private final OutboxService outbox;
    private final PlanService planService;
    public TaskService(TmsMapper mapper, TmsProperties properties, OutboxService outbox,
                       PlanService planService) {
        this.mapper = mapper; this.properties = properties; this.outbox = outbox;
        this.planService = planService;
    }

    /** 司机任务列表：司机强制本人；调度/管理员可按 driverId/date 过滤。已发布及之后的计划任务。 */
    public List<Map<String, Object>> tasks(Long requestedDriverId, String date) {
        CurrentUser user = CurrentUser.get();
        Long driverFilter = ScopeGuard.taskDriverFilter(user, requestedDriverId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> stop : mapper.listPlanStop()) {
            Map<String, Object> plan = mapper.planById(R.lng(stop, "planId"));
            if (plan == null) continue;
            if ("DRAFT".equals(R.str(plan, "status")) || "CANCELLED".equals(R.str(plan, "status"))) {
                continue; // 未发布计划司机不可见
            }
            if (driverFilter != null && !Objects.equals(driverFilter, R.lng(plan, "driverId"))) continue;
            if (date != null && !date.equals(R.str(plan, "deliveryDate"))) continue;
            out.add(planService.stopView(stop));
        }
        out.sort(Comparator.comparing((Map<String, Object> t) -> R.str(t, "deliveryDate"))
                .thenComparing(t -> R.lng(t, "planId"))
                .thenComparingInt(t -> R.int0(t, "seq")));
        return out;
    }

    private Map<String, Object> requireTask(long taskId) {
        Map<String, Object> stop = mapper.planStopById(taskId);
        if (stop == null) throw new BizException("配送任务不存在：" + taskId);
        Map<String, Object> plan = mapper.planById(R.lng(stop, "planId"));
        ScopeGuard.requirePlanVisible(CurrentUser.get(), plan);
        return stop;
    }

    /** 到店打卡：PENDING/EXCEPTION->ARRIVED，计划须已发车；滚动重算后续站 ETA。 */
    @Transactional
    public Map<String, Object> arrive(long taskId) {
        Map<String, Object> stop = requireTask(taskId);
        Map<String, Object> plan = mapper.planById(R.lng(stop, "planId"));
        if (!"DEPARTED".equals(R.str(plan, "status"))) {
            throw new BizException("计划未发车（当前 " + R.str(plan, "status") + "），不能到店打卡");
        }
        StateMachine.requireTask(R.str(stop, "status"), "ARRIVED");
        Map<String, Object> upd = new LinkedHashMap<>(stop);
        upd.put("status", "ARRIVED");
        upd.put("arrivedAt", ServiceSupport.nowTs());
        mapper.updatePlanStop(upd);
        rollEta(plan, R.int0(stop, "seq"));
        outbox.publish("DELIVERY_ARRIVED", String.valueOf(R.lng(plan, "id")), R.of(
                "planId", R.lng(plan, "id"), "planNo", R.str(plan, "planNo"),
                "taskId", taskId, "storeCode", R.str(stop, "storeCode"),
                "arrivedAt", upd.get("arrivedAt")));
        return planService.stopView(mapper.planStopById(taskId));
    }

    /**
     * POD 签收：{receivedQty, damagedQty, rejectedQty, signer}，须先到店。
     * 实收=应收且无破损拒收 -> SIGNED；实收>0 有缺损 -> PARTIAL；实收=0 -> REJECTED。
     * 全部停靠结案后计划 DEPARTED->COMPLETED。
     */
    @Transactional
    public Map<String, Object> sign(long taskId, Map<String, Object> body) {
        Map<String, Object> stop = requireTask(taskId);
        StateMachine.requireTask(R.str(stop, "status"), "SIGNED");
        String signer = R.requireText(body, "signer", "签收人");
        int received = R.int0(body, "receivedQty");
        int damaged = R.int0(body, "damagedQty");
        int rejected = R.int0(body, "rejectedQty");
        if (received < 0 || damaged < 0 || rejected < 0) {
            throw new BizException("签收数量不能为负数");
        }
        Map<String, Object> order = mapper.deliveryOrderById(R.lng(stop, "orderId"));
        int totalQty = order == null ? 0 : R.int0(order, "totalQty");
        if (received + damaged + rejected > totalQty) {
            throw new BizException("实收+破损+拒收（" + (received + damaged + rejected)
                    + "）超过配送单应收数量 " + totalQty);
        }
        String status = received == 0 ? "REJECTED"
                : (received == totalQty && damaged == 0 && rejected == 0) ? "SIGNED" : "PARTIAL";
        Map<String, Object> upd = new LinkedHashMap<>(stop);
        upd.put("status", status);
        upd.put("receivedQty", received);
        upd.put("damagedQty", damaged);
        upd.put("rejectedQty", rejected);
        upd.put("signer", signer);
        upd.put("signedAt", ServiceSupport.nowTs());
        mapper.updatePlanStop(upd);
        if (order != null) {
            Map<String, Object> ou = new LinkedHashMap<>(order);
            ou.put("status", status);
            mapper.updateDeliveryOrder(ou);
        }
        Map<String, Object> plan = mapper.planById(R.lng(stop, "planId"));
        // 签收回带关联订货单号（建单时保存的 requisitionNumber，旧单回退 sourceRef），
        // 订货系统据此推进订货单收货状态；aggregateId 用配送单号
        String requisitionNumber = order == null ? null : R.str(order, "requisitionNumber");
        if (requisitionNumber == null && order != null
                && !"MANUAL".equals(R.str(order, "source"))) {
            requisitionNumber = R.str(order, "sourceRef");
        }
        String orderNo = order == null ? null : R.str(order, "orderNo");
        outbox.publish("DELIVERY_SIGNED", orderNo != null ? orderNo : String.valueOf(R.lng(plan, "id")),
                R.of("contractVersion", 1,
                        "planId", R.lng(plan, "id"), "planNo", R.str(plan, "planNo"),
                        "taskId", taskId, "storeCode", R.str(stop, "storeCode"),
                        "orderNo", orderNo, "requisitionNumber", requisitionNumber,
                        "expectedQty", totalQty,
                        "receivedQty", received, "damagedQty", damaged,
                        "rejectedQty", rejected,
                        "signer", signer, "status", status,
                        "signedAt", upd.get("signedAt")));
        maybeCompletePlan(plan);
        return planService.stopView(mapper.planStopById(taskId));
    }

    /**
     * 冷链温度上报：{zone, temp}。超温落报警并，发 DELIVERY_EXCEPTION（TEMP_ALARM）。
     * 返回温度记录（含 thresholdMin/thresholdMax/alarm）。
     */
    @Transactional
    public Map<String, Object> temperature(long taskId, Map<String, Object> body) {
        Map<String, Object> stop = requireTask(taskId);
        String zone = R.requireText(body, "zone", "温区").toUpperCase();
        if (!TempZone.isValid(zone)) {
            throw new BizException("温区不合法：" + zone + "（应为 AMBIENT/CHILLED/FROZEN）");
        }
        BigDecimal temp = R.bd(body, "temp");
        if (temp == null) throw new BizException("温度 temp 不能为空");
        BigDecimal[] threshold = TempZone.threshold(zone);
        boolean alarm = TempZone.isAlarm(zone, temp);
        long id = mapper.nextId();
        Map<String, Object> row = R.of("id", id, "planId", R.lng(stop, "planId"),
                "taskId", taskId, "zone", zone, "temp", temp,
                "thresholdMin", threshold[0], "thresholdMax", threshold[1],
                "alarm", alarm ? 1 : 0, "recordedAt", ServiceSupport.nowTs(),
                "recordedBy", CurrentUser.get().getUsername());
        mapper.insertTemperatureLog(row);
        if (alarm) {
            Map<String, Object> plan = mapper.planById(R.lng(stop, "planId"));
            outbox.publish("DELIVERY_EXCEPTION", String.valueOf(R.lng(plan, "id")), R.of(
                    "planId", R.lng(plan, "id"), "planNo", R.str(plan, "planNo"),
                    "taskId", taskId, "storeCode", R.str(stop, "storeCode"),
                    "type", "TEMP_ALARM", "zone", zone, "temp", temp,
                    "thresholdMin", threshold[0], "thresholdMax", threshold[1]));
        }
        return mapper.temperatureLogById(id);
    }

    /**
     * 异常上报：{type, note, reassignDriverId?, reassignToPlanId?}。
     * 任务转 EXCEPTION 并发 DELIVERY_EXCEPTION；改派二选一：
     * reassignDriverId 换计划司机；reassignToPlanId 把本停靠点移到目标计划（草稿/已发布）末尾重排。
     */
    @Transactional
    public Map<String, Object> exception(long taskId, Map<String, Object> body) {
        Map<String, Object> stop = requireTask(taskId);
        StateMachine.requireTask(R.str(stop, "status"), "EXCEPTION");
        String type = R.requireText(body, "type", "异常类型");
        String note = R.str(body, "note");
        Map<String, Object> plan = mapper.planById(R.lng(stop, "planId"));

        Map<String, Object> upd = new LinkedHashMap<>(stop);
        upd.put("status", "EXCEPTION");
        upd.put("exceptionType", type);
        upd.put("exceptionNote", note);

        Long reassignToPlanId = R.lng(body, "reassignToPlanId");
        Long reassignDriverId = R.lng(body, "reassignDriverId");
        String reassignInfo = null;
        if (reassignToPlanId != null) {
            Map<String, Object> target = mapper.planById(reassignToPlanId);
            if (target == null) throw new BizException("改派目标计划不存在：" + reassignToPlanId);
            if (!"DRAFT".equals(R.str(target, "status"))
                    && !"PUBLISHED".equals(R.str(target, "status"))) {
                throw new BizException("改派目标计划须为草稿/已发布，当前：" + R.str(target, "status"));
            }
            int maxSeq = 0;
            for (Map<String, Object> s : ServiceSupport.stopsOf(mapper, reassignToPlanId)) {
                maxSeq = Math.max(maxSeq, R.int0(s, "seq"));
            }
            upd.put("planId", reassignToPlanId);
            upd.put("seq", maxSeq + 1);
            upd.put("status", "PENDING"); // 改派后新计划重新配送，异常信息保留
            reassignInfo = "改派到计划 " + R.str(target, "planNo");
        } else if (reassignDriverId != null) {
            if (mapper.driverById(reassignDriverId) == null) {
                throw new BizException("改派司机不存在：" + reassignDriverId);
            }
            Map<String, Object> pu = new LinkedHashMap<>(plan);
            pu.put("driverId", reassignDriverId);
            mapper.updatePlan(pu);
            reassignInfo = "改派司机 id=" + reassignDriverId;
        }
        mapper.updatePlanStop(upd);

        Map<String, Object> order = mapper.deliveryOrderById(R.lng(stop, "orderId"));
        if (order != null && reassignToPlanId == null) {
            Map<String, Object> ou = new LinkedHashMap<>(order);
            ou.put("status", "EXCEPTION");
            mapper.updateDeliveryOrder(ou);
        }
        outbox.publish("DELIVERY_EXCEPTION", String.valueOf(R.lng(plan, "id")), R.of(
                "planId", R.lng(plan, "id"), "planNo", R.str(plan, "planNo"),
                "taskId", taskId, "storeCode", R.str(stop, "storeCode"),
                "type", type, "note", note, "reassign", reassignInfo));
        Map<String, Object> view = planService.stopView(mapper.planStopById(taskId));
        view.put("reassign", reassignInfo);
        return view;
    }

    /** 全部停靠结案（签收/部分/拒收）则计划转 COMPLETED。 */
    private void maybeCompletePlan(Map<String, Object> plan) {
        if (!"DEPARTED".equals(R.str(plan, "status"))) return;
        for (Map<String, Object> s : ServiceSupport.stopsOf(mapper, R.lng(plan, "id"))) {
            if (!StateMachine.taskDone(R.str(s, "status"))) return;
        }
        Map<String, Object> upd = new LinkedHashMap<>(plan);
        StateMachine.requirePlan("DEPARTED", "COMPLETED");
        upd.put("status", "COMPLETED");
        upd.put("completedAt", ServiceSupport.nowTs());
        mapper.updatePlan(upd);
    }

    /**
     * ETA 滚动：以当前时刻为起点，从刚到店门店出发重算后续未到站 ETA
     * （行驶+时间窗等待+卸货），写回停靠点 eta。
     */
    private void rollEta(Map<String, Object> plan, int arrivedSeq) {
        List<Map<String, Object>> stops = ServiceSupport.stopsOf(mapper, R.lng(plan, "id"));
        Map<String, Object> currentStore = null;
        for (Map<String, Object> s : stops) {
            if (R.int0(s, "seq") == arrivedSeq) {
                currentStore = ServiceSupport.storeByCode(mapper, R.str(s, "storeCode"));
            }
        }
        if (currentStore == null) return;
        double curLat = R.bd0(currentStore, "lat").doubleValue();
        double curLng = R.bd0(currentStore, "lng").doubleValue();
        int clock = LocalDateTime.now().getHour() * 60 + LocalDateTime.now().getMinute()
                + R.int0(currentStore, "unloadMinutes");
        double speed = properties.getRoute().getAvgSpeedKmh();
        for (Map<String, Object> s : stops) {
            if (R.int0(s, "seq") <= arrivedSeq) continue;
            if (StateMachine.taskDone(R.str(s, "status"))) continue;
            Map<String, Object> store = ServiceSupport.storeByCode(mapper, R.str(s, "storeCode"));
            double leg = RouteOptimizer.distanceKm(curLat, curLng,
                    R.bd0(store, "lat").doubleValue(), R.bd0(store, "lng").doubleValue());
            clock += (int) Math.ceil(leg / speed * 60);
            int windowStart = RouteOptimizer.toMinutes(R.str(store, "windowStart"));
            if (clock < windowStart) clock = windowStart;
            Map<String, Object> upd = new LinkedHashMap<>(s);
            upd.put("eta", RouteOptimizer.toHhmm(clock));
            mapper.updatePlanStop(upd);
            clock += R.int0(store, "unloadMinutes");
            curLat = R.bd0(store, "lat").doubleValue();
            curLng = R.bd0(store, "lng").doubleValue();
        }
    }

    /** 温度记录列表（报表/排查用，可按 planId 过滤）。 */
    public List<Map<String, Object>> temperatures(Long planId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> t : mapper.listTemperatureLog()) {
            if (planId != null && !Objects.equals(planId, R.lng(t, "planId"))) continue;
            out.add(t);
        }
        return out;
    }
}
