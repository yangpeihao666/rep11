package com.sky.tms.service;

import com.alibaba.fastjson.JSON;
import com.sky.tms.common.BizException;
import com.sky.tms.common.R;
import com.sky.tms.mapper.TmsMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * 入站集成：inventory-events（ERP 发货）与 requisition-events（订货配送需求）生成配送单。
 * eventId 幂等（tms_event_log 唯一），处理失败进异常队列可重试。
 * Kafka 消费者与 /simulate 手工模拟走同一 handle 入口，口径一致（同 HR）。
 * payload 字段兼容多口径：storeCode 必填；deliveryDate/date 缺省今天；
 * totalQty/qty、totalWeightKg/weightKg、totalVolume/volume、zones/tempZone、
 * sourceRef/shipmentNo/requisitionNo/orderNo。
 */
@Service
public class IntegrationService {
    private final TmsMapper mapper;
    private final OrderService orderService;
    public IntegrationService(TmsMapper mapper, OrderService orderService) {
        this.mapper = mapper; this.orderService = orderService;
    }

    /** 统一入口；返回处理摘要。重复 eventId 返回 duplicate=true 不重复落库。 */
    public Map<String, Object> handle(String topic, String eventType, Map<String, Object> payload) {
        if (payload == null) payload = Collections.emptyMap();
        String eventId = R.str(payload, "eventId");
        if (eventId == null) eventId = UUID.randomUUID().toString();
        if (mapper.eventLogByEventId(eventId) != null) {
            return R.of("eventId", eventId, "duplicate", true, "status", "IGNORED");
        }
        try {
            Map<String, Object> result = dispatch(topic, eventType, payload);
            mapper.insertEventLog(R.of("id", mapper.nextId(), "eventId", eventId, "topic", topic,
                    "eventType", eventType, "payloadJson", JSON.toJSONString(payload),
                    "status", "PROCESSED", "createdAt", ServiceSupport.nowTs()));
            result.put("eventId", eventId);
            result.put("duplicate", false);
            result.put("status", "PROCESSED");
            return result;
        } catch (RuntimeException e) {
            // 异常队列：保留原始 payload 供修复后 retry，不吞错（向上抛给调用方/消费者决定 ack）
            mapper.insertExceptionRow(R.of("id", mapper.nextId(), "eventId", eventId, "topic", topic,
                    "eventType", eventType, "payloadJson", JSON.toJSONString(payload),
                    "errorMessage", e.getMessage(), "status", "OPEN", "retryCount", 0,
                    "createdAt", ServiceSupport.nowTs(), "updatedAt", ServiceSupport.nowTs()));
            throw e;
        }
    }

    @Transactional
    Map<String, Object> dispatch(String topic, String eventType, Map<String, Object> payload) {
        if ("inventory-events".equals(topic)) {
            if ("SHIPMENT_CREATED".equals(eventType) || "INVENTORY_SHIPPED".equals(eventType)
                    || "GOODS_ISSUED".equals(eventType) || "SHIPMENT_DISPATCHED".equals(eventType)) {
                return createDeliveryOrder(payload, "ERP_INVENTORY");
            }
        }
        if ("requisition-events".equals(topic)) {
            if ("DELIVERY_REQUESTED".equals(eventType) || "REQUISITION_APPROVED".equals(eventType)
                    || "DELIVERY_DEMAND".equals(eventType) || "REQUISITION_CREATED".equals(eventType)) {
                return createDeliveryOrder(payload, "REQUISITION");
            }
        }
        throw new BizException("不支持的事件：" + topic + "/" + eventType);
    }

    /** 发货/需求事件 -> 配送单（PENDING，待生成计划）。 */
    private Map<String, Object> createDeliveryOrder(Map<String, Object> payload, String source) {
        String storeCode = firstText(payload, "storeCode", "code");
        if (storeCode == null) throw new BizException("配送事件缺少 storeCode");
        String date = firstText(payload, "deliveryDate", "date", "expectedDate");
        if (date == null) date = LocalDate.now().toString();
        if (date.length() > 10) date = date.substring(0, 10);
        String centerCode = firstText(payload, "centerCode");
        int qty = firstInt(payload, "totalQty", "qty", "quantity");
        BigDecimal weight = firstBd(payload, "totalWeightKg", "weightKg", "weight");
        BigDecimal volume = firstBd(payload, "totalVolume", "volume");
        Object zones = payload.get("zones") != null ? payload.get("zones") : payload.get("tempZone");
        String sourceRef = firstText(payload, "sourceRef", "shipmentNo", "requisitionNo", "orderNo");
        Map<String, Object> order = orderService.createOrder(storeCode, date,
                centerCode == null ? "DC001" : centerCode, source, sourceRef,
                qty, weight, volume, ServiceSupport.zonesCsv(zones));
        return R.of("orderId", R.lng(order, "id"), "orderNo", R.str(order, "orderNo"),
                "storeCode", storeCode, "deliveryDate", date, "source", source);
    }

    public List<Map<String, Object>> outbox() { return mapper.listOutbox(); }
    public List<Map<String, Object>> exceptions() { return mapper.listExceptionRow(); }

    /** 异常重试：用原始 payload 重新走 handle（失败未写事件日志，可直接重试）。 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> retry(long id) {
        Map<String, Object> ex = mapper.exceptionRowById(id);
        if (ex == null) throw new BizException("异常记录不存在");
        if ("RESOLVED".equals(R.str(ex, "status"))) throw new BizException("异常已解决");
        Map<String, Object> payload = JSON.parseObject(R.str(ex, "payloadJson"), Map.class);
        Map<String, Object> result = handle(R.str(ex, "topic"), R.str(ex, "eventType"), payload);
        Map<String, Object> upd = new LinkedHashMap<>(ex);
        upd.put("status", "RESOLVED");
        upd.put("retryCount", R.int0(ex, "retryCount") + 1);
        upd.put("updatedAt", ServiceSupport.nowTs());
        mapper.updateExceptionRow(upd);
        return result;
    }

    private String firstText(Map<String, Object> m, String... keys) {
        for (String k : keys) {
            String v = R.str(m, k);
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return null;
    }

    private int firstInt(Map<String, Object> m, String... keys) {
        for (String k : keys) {
            if (m.get(k) != null) return R.int0(m, k);
        }
        return 0;
    }

    private BigDecimal firstBd(Map<String, Object> m, String... keys) {
        for (String k : keys) {
            BigDecimal v = R.bd(m, k);
            if (v != null) return v;
        }
        return BigDecimal.ZERO;
    }
}
