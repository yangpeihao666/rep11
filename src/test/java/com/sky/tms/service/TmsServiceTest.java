package com.sky.tms.service;

import com.sky.tms.common.*;
import com.sky.tms.config.TmsProperties;
import com.sky.tms.mapper.InMemoryTmsMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 服务层全流程（内存仓储+种子）：生成计划/发布/装车/发车/签收/成本关闭、
 * 司机权限隔离、集成幂等与异常队列、超载/温区拦截、温度报警。
 */
class TmsServiceTest {
    private InMemoryTmsMapper mapper;
    private PlanService planService;
    private TaskService taskService;
    private ReportService reportService;
    private IntegrationService integrationService;
    private OrderService orderService;
    private PortalService portalService;
    private String today;

    @BeforeEach
    void setUp() {
        mapper = new InMemoryTmsMapper(true);
        TmsProperties properties = new TmsProperties();
        OutboxService outbox = new OutboxService(mapper, properties);
        planService = new PlanService(mapper, properties, outbox);
        taskService = new TaskService(mapper, properties, outbox, planService);
        reportService = new ReportService(mapper, properties, outbox);
        orderService = new OrderService(mapper);
        integrationService = new IntegrationService(mapper, orderService);
        portalService = new PortalService(mapper);
        today = LocalDate.now().toString();
        CurrentUser.set(new CurrentUser(2L, "dispatcher", "调度员小林", "DISPATCHER", null));
    }

    @AfterEach
    void tearDown() {
        CurrentUser.clear();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> plansOf(Map<String, Object> generated) {
        return (List<Map<String, Object>>) generated.get("plans");
    }

    @Test
    void generateAssignsAllSeedOrdersWithinCapacity() {
        Map<String, Object> generated = planService.generate(R.of("date", today));
        List<Map<String, Object>> plans = plansOf(generated);
        assertFalse(plans.isEmpty());
        assertEquals(Collections.emptyList(), generated.get("unassignedOrderIds"),
                "种子 8 单应全部排上");
        int stops = 0;
        for (Map<String, Object> plan : plans) {
            assertEquals("DRAFT", plan.get("status"));
            // 容量校验：计划载重不超车辆上限
            Map<String, Object> vehicle = mapper.vehicleById(R.lng(plan, "vehicleId"));
            assertTrue(R.bd0(plan, "totalWeightKg").compareTo(R.bd0(vehicle, "capacityKg")) <= 0);
            stops += ((List<?>) plan.get("stops")).size();
        }
        assertEquals(8, stops);
        // 配送单转 PLANNED
        for (Map<String, Object> o : orderService.list(today, null, null)) {
            assertEquals("PLANNED", o.get("status"));
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void fullFlowPublishLoadDepartSignCloseCost() {
        Map<String, Object> generated = planService.generate(R.of("date", today));
        Map<String, Object> plan = plansOf(generated).get(0);
        long planId = R.lng(plan, "id");

        // 未发布不能装车/发车（状态机）
        assertThrows(BizException.class, () -> planService.loadConfirm(planId));
        planService.publish(planId);
        assertThrows(BizException.class, () -> planService.depart(planId, R.of("sealNo", "S1")));

        Map<String, Object> loading = planService.loadingList(planId);
        assertEquals(Boolean.TRUE, loading.get("ok"));
        List<Map<String, Object>> loadOrder = (List<Map<String, Object>>) loading.get("loadOrder");
        // 装车逆序：第一件装的是最后一站
        List<Map<String, Object>> stops = (List<Map<String, Object>>) plan.get("stops");
        assertEquals(stops.get(stops.size() - 1).get("storeCode"), loadOrder.get(0).get("storeCode"));

        planService.loadConfirm(planId);
        // 封签号必填
        assertThrows(BizException.class, () -> planService.depart(planId, R.of()));
        Map<String, Object> departed = planService.depart(planId, R.of("sealNo", "SEAL-T-001"));
        assertEquals("DEPARTED", departed.get("status"));
        assertTrue(hasOutbox("DELIVERY_DEPARTED"));

        // 逐站到店+签收（第一站部分签收带破损）
        boolean first = true;
        for (Map<String, Object> stop : stops) {
            long taskId = R.lng(stop, "id");
            // 未到店不能签收
            final boolean isFirst = first;
            assertThrows(BizException.class, () -> taskService.sign(taskId,
                    R.of("receivedQty", 1, "signer", "店长")));
            taskService.arrive(taskId);
            int totalQty = R.int0(stop, "totalQty");
            Map<String, Object> signed = isFirst
                    ? taskService.sign(taskId, R.of("receivedQty", totalQty - 2,
                            "damagedQty", 1, "rejectedQty", 1, "signer", "店长"))
                    : taskService.sign(taskId, R.of("receivedQty", totalQty, "signer", "店长"));
            assertEquals(isFirst ? "PARTIAL" : "SIGNED", signed.get("status"));
            first = false;
        }
        assertTrue(hasOutbox("DELIVERY_ARRIVED"));
        assertTrue(hasOutbox("DELIVERY_SIGNED"));
        assertEquals("COMPLETED", mapper.planById(planId).get("status"));

        // 成本关闭：分摊合计 == 总成本，重复关闭幂等
        Map<String, Object> cost = reportService.closeCost(planId);
        List<Map<String, Object>> allocations = (List<Map<String, Object>>) cost.get("allocations");
        BigDecimal sum = BigDecimal.ZERO;
        for (Map<String, Object> a : allocations) sum = sum.add(R.bd0(a, "amount"));
        assertEquals(0, R.bd0(cost, "totalCost").compareTo(sum));
        int outboxBefore = mapper.listOutbox().size();
        Map<String, Object> again = reportService.closeCost(planId);
        assertEquals(cost.get("id"), again.get("id"));
        assertEquals(outboxBefore, mapper.listOutbox().size(), "幂等关闭不重复发事件");
        assertTrue(hasOutbox("DELIVERY_COST_CLOSED"));
        assertEquals("COST_CLOSED", mapper.planById(planId).get("status"));
    }

    @Test
    void adjustReorderAndSwapVehicleValidation() {
        Map<String, Object> generated = planService.generate(R.of("date", today));
        Map<String, Object> plan = plansOf(generated).get(0);
        long planId = R.lng(plan, "id");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> stops = (List<Map<String, Object>>) plan.get("stops");
        List<String> reversed = new ArrayList<>();
        for (int i = stops.size() - 1; i >= 0; i--) {
            reversed.add(R.str(stops.get(i), "storeCode"));
        }
        // 反序可能晚到被拦截或成功；用原序调整应成功且顺序不变
        List<String> original = new ArrayList<>();
        for (Map<String, Object> s : stops) original.add(R.str(s, "storeCode"));
        Map<String, Object> adjusted = planService.adjust(planId, R.of("storeOrder", original));
        assertEquals("DRAFT", adjusted.get("status"));
        // storeOrder 缺门店拦截
        assertThrows(BizException.class, () -> planService.adjust(planId,
                R.of("storeOrder", Collections.singletonList(original.get(0)))));
        // 换常温小车（24 号 1500kg AMBIENT）：含冷藏/冷冻或超载应拦截
        assertThrows(BizException.class, () -> planService.adjust(planId, R.of("vehicleId", 24L)));
        // 发布后不能再调整
        planService.publish(planId);
        assertThrows(BizException.class, () -> planService.adjust(planId,
                R.of("storeOrder", reversed)));
    }

    @Test
    void driverOnlySeesOwnTasks() {
        Map<String, Object> generated = planService.generate(R.of("date", today));
        for (Map<String, Object> plan : plansOf(generated)) {
            planService.publish(R.lng(plan, "id"));
        }
        // driver1 绑定 D001(id=11)
        CurrentUser.set(new CurrentUser(3L, "driver1", "司机田中", "DRIVER", 11L));
        List<Map<String, Object>> myTasks = taskService.tasks(12L, today); // 传别人 id 也强制本人
        for (Map<String, Object> t : myTasks) {
            assertEquals(11L, R.lng(t, "driverId"));
        }
        // 操作其他司机任务被拒
        CurrentUser.set(new CurrentUser(2L, "dispatcher", "调度", "DISPATCHER", null));
        List<Map<String, Object>> all = taskService.tasks(null, today);
        Map<String, Object> otherTask = null;
        for (Map<String, Object> t : all) {
            if (!Objects.equals(11L, R.lng(t, "driverId"))) { otherTask = t; break; }
        }
        assertNotNull(otherTask, "应有分配给其他司机的任务");
        long otherTaskId = R.lng(otherTask, "id");
        CurrentUser.set(new CurrentUser(3L, "driver1", "司机田中", "DRIVER", 11L));
        assertThrows(BizException.class, () -> taskService.arrive(otherTaskId));
        assertThrows(BizException.class, () -> taskService.temperature(otherTaskId,
                R.of("zone", "CHILLED", "temp", 3)));
    }

    @Test
    void temperatureAlarmAndExceptionReassign() {
        Map<String, Object> generated = planService.generate(R.of("date", today));
        Map<String, Object> plan = plansOf(generated).get(0);
        long planId = R.lng(plan, "id");
        planService.publish(planId);
        planService.loadConfirm(planId);
        planService.depart(planId, R.of("sealNo", "SEAL-T-002"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> stops = (List<Map<String, Object>>) plan.get("stops");
        long taskId = R.lng(stops.get(0), "id");

        Map<String, Object> ok = taskService.temperature(taskId, R.of("zone", "CHILLED", "temp", 3.4));
        assertEquals(0, R.int0(ok, "alarm"));
        Map<String, Object> alarm = taskService.temperature(taskId,
                R.of("zone", "CHILLED", "temp", 6.2));
        assertEquals(1, R.int0(alarm, "alarm"));
        assertTrue(hasOutbox("DELIVERY_EXCEPTION"));

        // 异常上报 + 改派司机
        Map<String, Object> ex = taskService.exception(taskId,
                R.of("type", "VEHICLE_BREAKDOWN", "note", "车辆故障", "reassignDriverId", 14L));
        assertEquals("EXCEPTION", ex.get("status"));
        assertEquals(14L, R.lng(mapper.planById(planId), "driverId"));
    }

    @Test
    void integrationIdempotentAndExceptionQueue() {
        // ERP 发货只认 REQUISITION_SHIPPED：建单待装车并保存关联订货单号
        Map<String, Object> payload = R.of("eventId", "evt-001", "storeCode", "SH001",
                "requisitionNumber", "REQ-X-1", "pickingNo", "PK-X-1",
                "items", List.of(R.of("itemCode", "SKU1", "quantity", "50")));
        Map<String, Object> first = integrationService.handle(
                "inventory-events", "REQUISITION_SHIPPED", payload);
        assertEquals(Boolean.FALSE, first.get("duplicate"));
        assertEquals("READY_TO_LOAD", first.get("orderStatus"));
        assertEquals("REQ-X-1", first.get("requisitionNumber"));
        int ordersBefore = mapper.listDeliveryOrder().size();
        Map<String, Object> dup = integrationService.handle(
                "inventory-events", "REQUISITION_SHIPPED", payload);
        assertEquals(Boolean.TRUE, dup.get("duplicate"));
        assertEquals(ordersBefore, mapper.listDeliveryOrder().size(), "重复 eventId 不重复建单");

        // 其余 inventory-events 登记忽略，不建单不进异常
        Map<String, Object> ignored = integrationService.handle(
                "inventory-events", "PURCHASE_RECEIVED",
                R.of("eventId", "evt-ign-1", "storeCode", "SH001", "receiptNo", "RC-1"));
        assertEquals("IGNORED", ignored.get("status"));
        assertEquals(ordersBefore, mapper.listDeliveryOrder().size());
        assertEquals(0, integrationService.exceptions().size());

        // 订货批准建预排单：expectedDeliveryDate/qty/weightKg 正确解析
        Map<String, Object> req = integrationService.handle("requisition-events",
                "REQUISITION_APPROVED", R.of("eventId", "evt-002", "storeCode", "SH005",
                        "requisitionNumber", "REQ-X-2", "expectedDeliveryDate", today,
                        "qty", 30, "weightKg", 200, "tempZone", "AMBIENT"));
        assertEquals("REQUISITION", req.get("source"));
        assertEquals("PENDING", req.get("orderStatus"));
        Map<String, Object> preOrder = mapper.deliveryOrderById(R.lng(req, "orderId"));
        assertEquals(30, R.int0(preOrder, "totalQty"));
        assertEquals(0, R.bd0(preOrder, "totalWeightKg").compareTo(new BigDecimal("200")));
        assertEquals(today, preOrder.get("deliveryDate"));

        // 坏事件（门店未建档）进异常队列
        assertThrows(BizException.class, () -> integrationService.handle(
                "inventory-events", "REQUISITION_SHIPPED",
                R.of("eventId", "evt-bad", "storeCode", "SH999",
                        "requisitionNumber", "REQ-BAD", "totalQty", 1)));
        assertEquals(1, integrationService.exceptions().size());
        assertEquals("OPEN", integrationService.exceptions().get(0).get("status"));
    }

    @Test
    void reportSummaryAndPortalTodos() {
        Map<String, Object> summary = reportService.summary(null);
        assertTrue(R.int0(summary, "planCount") >= 1); // 昨日种子计划
        assertTrue(R.bd0(summary, "totalCost").signum() > 0);
        assertTrue(R.int0(summary, "tempAlarmCount") >= 1); // 昨日超温样本

        Map<String, Object> todos = portalService.todos();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) todos.get("items");
        Set<String> types = new HashSet<>();
        for (Map<String, Object> i : items) types.add(R.str(i, "type"));
        assertTrue(types.contains("PENDING_ORDER"));
        assertTrue(types.contains("VEHICLE_EXPIRY")); // V4 车检 +12 天
        assertTrue(types.contains("LICENSE_EXPIRY")); // D005 驾照 +20 天
        assertTrue(types.contains("TEMP_ALARM"));
    }

    private boolean hasOutbox(String eventType) {
        for (Map<String, Object> o : mapper.listOutbox()) {
            if (eventType.equals(o.get("eventType"))) return true;
        }
        return false;
    }
}
