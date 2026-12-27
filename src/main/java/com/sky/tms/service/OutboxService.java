package com.sky.tms.service;

import com.alibaba.fastjson.JSON;
import com.sky.tms.common.R;
import com.sky.tms.config.TmsProperties;
import com.sky.tms.mapper.TmsMapper;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

/**
 * 配送事件 Outbox：业务事务内只落库（delivery-events），发布器异步发送。
 * Kafka 关闭时只落库不发送（演示/联调可查表），开启后由 OutboxPublisher 投递。
 * eventId 可由调用方给确定性幂等键（如 DELIVERY_COST_CLOSED-{planId}）：
 * 同键重复发布直接返回既有事件，不重复落库。
 */
@Service
public class OutboxService {
    private final TmsMapper mapper;
    private final TmsProperties properties;
    public OutboxService(TmsMapper mapper, TmsProperties properties) {
        this.mapper = mapper; this.properties = properties;
    }

    public String publish(String eventType, String aggregateId, Map<String, Object> payload) {
        return publish(eventType, aggregateId, payload, UUID.randomUUID().toString());
    }

    public String publish(String eventType, String aggregateId,
                          Map<String, Object> payload, String eventId) {
        if (mapper.outboxByEventId(eventId) != null) {
            return eventId; // 幂等：同 eventId 已落库，不重复发布
        }
        // 信封与集团口径一致：contractVersion/occurredAt 必备，消费方按 eventId 幂等
        Map<String, Object> envelope = R.of("eventId", eventId, "eventType", eventType,
                "contractVersion", 1, "occurredAt", java.time.LocalDateTime.now().toString(),
                "source", "sky-tms", "aggregateId", aggregateId, "payload", payload);
        mapper.insertOutbox(R.of("id", mapper.nextId(), "eventId", eventId,
                "topic", properties.getKafka().getDeliveryTopic(), "eventType", eventType,
                "aggregateId", aggregateId, "payloadJson", JSON.toJSONString(envelope),
                "status", "PENDING", "attempts", 0,
                "createdAt", ServiceSupport.nowTs(), "sentAt", null));
        return eventId;
    }
}
