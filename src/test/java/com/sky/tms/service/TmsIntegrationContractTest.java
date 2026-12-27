package com.sky.tms.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.sky.tms.common.BizException;
import com.sky.tms.common.CurrentUser;
import com.sky.tms.common.R;
import com.sky.tms.config.TmsProperties;
import com.sky.tms.mapper.InMemoryTmsMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 八系统联动补强单测（TMS）：成本按门店拆条、签收回带订货单号、
 * 批准预排/取消联动/取消墓碑、ERP 发货更新预排、WMS 集货待装车、
 * 缺 eventId 拒绝、解析失败进异常、健康汇总。
 */
class TmsIntegrationContractTest {
    private InMemoryTmsMapper mapper;
    private IntegrationService integration;
    private PlanService planService;
    private TaskService taskService;
    private ReportService reportService;
    private String today;

    @BeforeEach
    void setUp() {
        mapper = new InMemoryTmsMapper(true);
        TmsProperties properties = new TmsProperties();
        OutboxService outbox = new OutboxService(mapper, properties);
        planService = new PlanService(mapper, properties, outbox);
        taskService = new TaskService(mapper, properties, outbox, planService);
        reportService = new ReportService(mapper, properties, outbox);
        integration = new IntegrationService(mapper, new OrderService(mapper));
        today = LocalDate.now().toString();
        CurrentUser.set(new CurrentUser(2L, "dispatcher", "调度员小林", "DISPATCHER", null));
    }

    @AfterEach
    void tearDown() { CurrentUser.clear(); }

    @Test
    void 批准预排发货更新取消联动与墓碑() {
        // 批准：items 汇总 qty，expectedDeliveryDate 生效，预排 PENDING
        Map<String, Object> approved = integration.handle("requisition-events",
                "REQUISITION_APPROVED", R.of("eventId", "evt-ap-1", "storeCode", "SH001",
                        "requisitionNumber", "REQ-C-1", "expectedDeliveryDate", today,
                        "items", List.of(R.of("itemCode", "A", "quantity", "10", "weightKg", "60"),
                                R.of("itemCode", "B", "quantity", 5, "weightKg", 40))));
        assertEquals("PENDING", approved.get("orderStatus"));
        Map<String, Object> order = mapper.deliveryOrderById(R.lng(approved, "orderId"));
        assertEquals(15, R.int0(order, "totalQty"));
        assertEquals(0, R.bd0(order, "totalWeightKg").compareTo(new BigDecimal("100")));

        // ERP 发货同订货单号：更新同一单推进待装车，不重复建单
        int before = mapper.listDeliveryOrder().size();
        Map<String, Object> shipped = integration.handle("inventory-events",
                "REQUISITION_SHIPPED", R.of("eventId", "evt-sh-1", "storeCode", "SH001",
                        "requisitionNumber", "REQ-C-1", "pickingNo", "PK-C-1",
                        "items", List.of(R.of("itemCode", "A", "quantity", "15"))));
        assertEquals(approved.get("orderId"), shipped.get("orderId"));
        assertEquals("READY_TO_LOAD", shipped.get("orderStatus"));
        assertEquals(before, mapper.listDeliveryOrder().size());

        // 取消联动：待装车单取消
        Map<String, Object> cancelled = integration.handle("requisition-events",
                "REQUISITION_CANCELLED", R.of("eventId", "evt-cx-1", "storeCode", "SH001",
                        "requisitionNumber", "REQ-C-1"));
        assertEquals(Boolean.TRUE, cancelled.get("cancelled"));
        assertEquals("CANCELLED",
                mapper.deliveryOrderById(R.lng(approved, "orderId")).get("status"));

        // 取消先于批准：墓碑挡住后续批准建单
        integration.handle("requisition-events", "REQUISITION_CANCELLED",
                R.of("eventId", "evt-cx-2", "storeCode", "SH002",
                        "requisitionNumber", "REQ-C-2"));
        Map<String, Object> late = integration.handle("requisition-events",
                "REQUISITION_APPROVED", R.of("eventId", "evt-ap-2", "storeCode", "SH002",
                        "requisitionNumber", "REQ-C-2", "expectedDeliveryDate", today,
                        "qty", 10, "weightKg", 50));
        assertEquals("IGNORED", late.get("status"));
    }

    @Test
    void 集货完成按门店建待装车单() {
        Map<String, Object> res = integration.handle("wms-events", "COLLECTION_COMPLETED",
                R.of("eventId", "evt-wms-1", "waveCode", "WAVE-1", "routeCode", "R-EAST-01",
                        "labels", List.of(
                                R.of("orderCode", "REQ-W-1", "storeCode", "SH001",
                                        "labelCode", "LBL-1", "weightKg", 120),
                                R.of("orderCode", "REQ-W-2", "storeCode", "SH002",
                                        "labelCode", "LBL-2", "weightKg", 80))));
        assertEquals(2, R.int0(res, "orderCount"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> orders = (List<Map<String, Object>>) res.get("orders");
        for (Map<String, Object> o : orders) {
            assertEquals("READY_TO_LOAD", o.get("orderStatus"));
        }
        // 无门店无关联键进异常，不静默丢弃
        assertThrows(BizException.class, () -> integration.handle("wms-events",
                "COLLECTION_COMPLETED", R.of("eventId", "evt-wms-2", "waveCode", "WAVE-2",
                        "labels", List.of("LBL-9"))));
        assertEquals(1, integration.exceptions().size());
        // wms 其余事件忽略不进异常
        Map<String, Object> ignored = integration.handle("wms-events", "PUTAWAY_COMPLETED",
                R.of("eventId", "evt-wms-3", "inboundCode", "IN-1"));
        assertEquals("IGNORED", ignored.get("status"));
        assertEquals(1, integration.exceptions().size());
    }

    @Test
    void 缺eventId拒绝与解析失败进异常() {
        assertThrows(BizException.class, () -> integration.handle(
                "requisition-events", "REQUISITION_APPROVED",
                R.of("storeCode", "SH001", "requisitionNumber", "REQ-NOID")));
        integration.recordParseFailure("wms-events", "{bad", "syntax");
        assertEquals(2, integration.exceptions().size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void 成本按门店拆条与签收回带订货单号() {
        // 给种子单挂订货单号，签收事件须回带
        Map<String, Object> seed = mapper.listDeliveryOrder().stream()
                .filter(o -> today.equals(R.str(o, "deliveryDate")))
                .findFirst().orElseThrow();
        Map<String, Object> upd = new java.util.LinkedHashMap<>(seed);
        upd.put("requisitionNumber", "REQ-SIGN-1");
        mapper.updateDeliveryOrder(upd);

        Map<String, Object> generated = planService.generate(R.of("date", today));
        List<Map<String, Object>> plans = (List<Map<String, Object>>) generated.get("plans");
        Map<String, Object> plan = plans.get(0);
        long planId = R.lng(plan, "id");
        // 签完全部计划（挂订货单号的种子单可能不在第一个计划）
        for (Map<String, Object> pl : plans) {
            long pid = R.lng(pl, "id");
            planService.publish(pid);
            planService.loadConfirm(pid);
            planService.depart(pid, R.of("sealNo", "SEAL-C-" + pid));
            for (Map<String, Object> stop : (List<Map<String, Object>>) pl.get("stops")) {
                long taskId = R.lng(stop, "id");
                taskService.arrive(taskId);
                taskService.sign(taskId, R.of("receivedQty", R.int0(stop, "totalQty") - 1,
                        "damagedQty", 1, "signer", "店长"));
            }
        }
        // 签收事件：payload 带 requisitionNumber/storeCode/实收/破损，信封顶层齐全
        boolean signedChecked = false;
        for (Map<String, Object> o : mapper.listOutbox()) {
            if (!"DELIVERY_SIGNED".equals(R.str(o, "eventType"))) continue;
            JSONObject env = JSON.parseObject(R.str(o, "payloadJson"));
            assertEquals(1, env.getIntValue("contractVersion"));
            assertTrue(env.getIntValue("aggregateVersion") >= 1);
            JSONObject pl = env.getJSONObject("payload");
            assertNotNull(pl.getString("storeCode"));
            assertTrue(pl.containsKey("receivedQty") && pl.containsKey("damagedQty"));
            if ("REQ-SIGN-1".equals(pl.getString("requisitionNumber"))) signedChecked = true;
        }
        assertTrue(signedChecked, "签收事件应回带建单时保存的 requisitionNumber");

        // 成本关闭：按门店拆条，每条 aggregateId=月份+门店，金额字符串
        reportService.closeCost(planId);
        int costEvents = 0;
        BigDecimal sum = BigDecimal.ZERO;
        for (Map<String, Object> o : mapper.listOutbox()) {
            if (!"DELIVERY_COST_CLOSED".equals(R.str(o, "eventType"))) continue;
            costEvents++;
            JSONObject env = JSON.parseObject(R.str(o, "payloadJson"));
            JSONObject pl = env.getJSONObject("payload");
            assertEquals(today.substring(0, 7) + ":" + pl.getString("storeCode"),
                    env.getString("aggregateId"));
            assertEquals(today.substring(0, 7), pl.getString("month"));
            assertTrue(pl.getString("totalDeliveryCost").matches("\\d+\\.\\d{2}"),
                    pl.getString("totalDeliveryCost"));
            assertNotNull(pl.getString("costCloseNo"));
            sum = sum.add(new BigDecimal(pl.getString("totalDeliveryCost")));
        }
        assertTrue(costEvents >= 1);
        assertEquals(0, sum.compareTo(R.bd0(reportService.costView(planId), "totalCost")
                .setScale(2, java.math.RoundingMode.HALF_UP)));
    }

    @Test
    void 健康汇总() {
        Map<String, Object> health = integration.health();
        assertEquals("sky-tms", health.get("system"));
        assertEquals("UP", health.get("status"));
    }

    /**
     * 契约原文落盘：DELIVERY_COST_CLOSED（按门店拆条）与 DELIVERY_SIGNED
     * Outbox 原文写到 target/contract/，供财务契约测试夹具取用（禁止手搓）。
     */
    @Test
    @SuppressWarnings("unchecked")
    void 契约原文落盘() throws Exception {
        Map<String, Object> generated = planService.generate(R.of("date", today));
        List<Map<String, Object>> plans = (List<Map<String, Object>>) generated.get("plans");
        for (Map<String, Object> pl : plans) {
            long pid = R.lng(pl, "id");
            planService.publish(pid);
            planService.loadConfirm(pid);
            planService.depart(pid, R.of("sealNo", "SEAL-F-" + pid));
            for (Map<String, Object> stop : (List<Map<String, Object>>) pl.get("stops")) {
                long taskId = R.lng(stop, "id");
                taskService.arrive(taskId);
                taskService.sign(taskId, R.of("receivedQty", R.int0(stop, "totalQty"),
                        "signer", "店长"));
            }
            reportService.closeCost(pid);
        }
        String cost = mapper.listOutbox().stream()
                .filter(o -> "DELIVERY_COST_CLOSED".equals(R.str(o, "eventType")))
                .map(o -> R.str(o, "payloadJson")).findFirst().orElseThrow();
        String signed = mapper.listOutbox().stream()
                .filter(o -> "DELIVERY_SIGNED".equals(R.str(o, "eventType")))
                .map(o -> R.str(o, "payloadJson")).findFirst().orElseThrow();
        java.nio.file.Path dir = java.nio.file.Paths.get("target/contract");
        java.nio.file.Files.createDirectories(dir);
        java.nio.file.Files.writeString(dir.resolve("tms-delivery-cost-closed.json"), cost);
        java.nio.file.Files.writeString(dir.resolve("tms-delivery-signed.json"), signed);
    }
}
