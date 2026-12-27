package com.sky.tms.integration;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.sky.tms.service.IntegrationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * Kafka 入站消费者（开关默认关，关时不装配）：
 * inventory-events（ERP，只认 REQUISITION_SHIPPED）、
 * requisition-events（订货批准预排/取消联动）、
 * wms-events（WMS 集货完成 -> 待装车）。
 * ack-mode manual：处理完成（成功/幂等/忽略/失败进异常）才 ack；
 * 解析失败原文进异常队列后 ack，避免毒丸阻塞分区。
 * 信封顶层字段优先于 payload 旧位置，兼容旧生产方扁平形态。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "sky.tms.kafka", name = "enabled", havingValue = "true")
public class TmsEventConsumer {
    private final IntegrationService integration;
    public TmsEventConsumer(IntegrationService integration) { this.integration = integration; }

    @KafkaListener(topics = "${sky.tms.kafka.inventory-topic:inventory-events}", groupId = "sky-tms")
    public void onInventory(String message, Acknowledgment ack) { handle("inventory-events", message, ack); }

    @KafkaListener(topics = "${sky.tms.kafka.requisition-topic:requisition-events}", groupId = "sky-tms")
    public void onRequisition(String message, Acknowledgment ack) { handle("requisition-events", message, ack); }

    @KafkaListener(topics = "${sky.tms.kafka.wms-topic:wms-events}", groupId = "sky-tms")
    public void onWms(String message, Acknowledgment ack) { handle("wms-events", message, ack); }

    @SuppressWarnings("unchecked")
    private void handle(String topic, String message, Acknowledgment ack) {
        try {
            JSONObject envelope = JSON.parseObject(message);
            if (envelope == null) throw new IllegalArgumentException("事件不是 JSON 对象");
            String eventType = envelope.getString("eventType");
            JSONObject payload = envelope.getJSONObject("payload");
            Map<String, Object> payloadMap = payload == null
                    ? new HashMap<>() : JSON.parseObject(payload.toJSONString(), Map.class);
            if (eventType == null) eventType = String.valueOf(payloadMap.get("eventType"));
            for (String k : new String[]{"eventId", "contractVersion", "aggregateId",
                    "aggregateVersion", "correctionOf", "occurredAt"}) {
                if (envelope.get(k) != null) payloadMap.put(k, envelope.get(k));
            }
            integration.handle(topic, eventType, payloadMap);
        } catch (com.alibaba.fastjson.JSONException | IllegalArgumentException e) {
            // 解析失败：原文进异常队列后 ack，不堵分区
            log.warn("配送事件解析失败已进异常队列 topic={} err={}", topic, e.getMessage());
            try { integration.recordParseFailure(topic, message, e.getMessage()); }
            catch (RuntimeException ignored) { /* 异常登记再失败只能靠日志 */ }
        } catch (RuntimeException e) {
            // handle 内部失败已进异常队列
            log.warn("配送事件处理失败已进异常队列 topic={} err={}", topic, e.getMessage());
        } finally {
            if (ack != null) ack.acknowledge();
        }
    }
}
