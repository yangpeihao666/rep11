package com.sky.tms.integration;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.sky.tms.service.IntegrationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Kafka 入站消费者（开关默认关，关时不装配）：inventory-events（ERP 发货）与
 * requisition-events（订货配送需求）生成配送单。
 * 信封 {eventId,eventType,payload} 与 simulate 同构；处理成功才 ack，
 * 失败进异常队列后 ack 避免毒丸阻塞分区（重试走异常队列接口）。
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

    @SuppressWarnings("unchecked")
    private void handle(String topic, String message, Acknowledgment ack) {
        try {
            JSONObject envelope = JSON.parseObject(message);
            String eventType = envelope.getString("eventType");
            JSONObject payload = envelope.getJSONObject("payload");
            Map<String, Object> payloadMap = payload == null
                    ? new java.util.HashMap<>() : JSON.parseObject(payload.toJSONString(), Map.class);
            if (envelope.getString("eventId") != null) payloadMap.put("eventId", envelope.getString("eventId"));
            integration.handle(topic, eventType, payloadMap);
        } catch (RuntimeException e) {
            log.warn("配送事件处理失败已进异常队列 topic={} err={}", topic, e.getMessage());
        } finally {
            if (ack != null) ack.acknowledge();
        }
    }
}
