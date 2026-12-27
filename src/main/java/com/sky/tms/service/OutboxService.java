package com.sky.tms.service;

import com.alibaba.fastjson.JSON;
import com.sky.tms.common.R;
import com.sky.tms.config.TmsProperties;
import com.sky.tms.mapper.TmsMapper;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 配送事件 Outbox：业务事务内只落库（delivery-events），发布器异步发送。
 * Kafka 关闭时只落库不发送（演示/联调可查表），开启后由 OutboxPublisher 投递。
 * 统一信封（八系统口径）：顶层 eventId/contractVersion/eventType/aggregateId/
 * aggregateVersion/occurredAt/payload，payload 内同步 contractVersion/
 * aggregateVersion（及修正事件 correctionOf），消费方读哪层一致。
 * eventId 一律确定性：调用方给业务幂等键（如 DELIVERY_COST_CLOSED-{planId}-{storeCode}），
 * 未给时按 eventType+aggregateId+payload 内容哈希派生，禁止随机——同内容重发
 * 落到同一 eventId 被幂等挡下，不同内容（修正）自然生成新事件。
 */
@Service
public class OutboxService {
    private final TmsMapper mapper;
    private final TmsProperties properties;
    public OutboxService(TmsMapper mapper, TmsProperties properties) {
        this.mapper = mapper; this.properties = properties;
    }

    public String publish(String eventType, String aggregateId, Map<String, Object> payload) {
        return publish(eventType, aggregateId, payload, null, null, null);
    }

    public String publish(String eventType, String aggregateId,
                          Map<String, Object> payload, String eventId) {
        return publish(eventType, aggregateId, payload, eventId, null, null);
    }

    /**
     * 全量发布：aggregateVersion 为空时按同 aggregateId+eventType 已有条数+1 派生；
     * correctionOf 非空表示修正事件（指向被修正的原 eventId），财务据此红冲重记。
     */
    public String publish(String eventType, String aggregateId, Map<String, Object> payload,
                          String eventId, Integer aggregateVersion, String correctionOf) {
        Map<String, Object> body = new LinkedHashMap<>();
        if (payload != null) body.putAll(payload);
        body.putIfAbsent("contractVersion", 1);
        if (eventId == null || eventId.trim().isEmpty()) {
            eventId = deterministicId(eventType, aggregateId, body);
        }
        if (mapper.outboxByEventId(eventId) != null) {
            return eventId; // 幂等：同 eventId 已落库，不重复发布
        }
        int version = aggregateVersion != null ? aggregateVersion
                : (int) mapper.listOutbox().stream()
                        .filter(o -> eventType.equals(R.str(o, "eventType"))
                                && String.valueOf(aggregateId).equals(R.str(o, "aggregateId")))
                        .count() + 1;
        body.put("aggregateVersion", version);
        if (correctionOf != null) body.put("correctionOf", correctionOf);
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId);
        envelope.put("contractVersion", 1);
        envelope.put("eventType", eventType);
        envelope.put("aggregateId", aggregateId);
        envelope.put("aggregateVersion", version);
        if (correctionOf != null) envelope.put("correctionOf", correctionOf);
        envelope.put("occurredAt", java.time.LocalDateTime.now().toString());
        envelope.put("source", "sky-tms");
        envelope.put("payload", body);
        mapper.insertOutbox(R.of("id", mapper.nextId(), "eventId", eventId,
                "topic", properties.getKafka().getDeliveryTopic(), "eventType", eventType,
                "aggregateId", aggregateId, "payloadJson", JSON.toJSONString(envelope),
                "status", "PENDING", "attempts", 0,
                "createdAt", ServiceSupport.nowTs(), "sentAt", null));
        return eventId;
    }

    /** 确定性 eventId：内容哈希派生，同内容重发同 id（幂等），禁止随机 UUID。 */
    static String deterministicId(String eventType, String aggregateId, Map<String, Object> payload) {
        try {
            String raw = eventType + "|" + aggregateId + "|" + JSON.toJSONString(payload);
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 16; i++) hex.append(String.format("%02x", digest[i]));
            return eventType + "-" + hex;
        } catch (Exception e) {
            throw new IllegalStateException("eventId 派生失败", e);
        }
    }
}
