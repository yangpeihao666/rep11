package com.sky.tms.integration;

import com.sky.tms.common.R;
import com.sky.tms.config.TmsProperties;
import com.sky.tms.mapper.TmsMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Outbox 发布器：定时扫 PENDING 投递 delivery-events（单轮批量上限 50）。
 * Kafka 关闭（默认）只落库不发送、不改状态；开启后发送成功标 SENT，
 * 失败 attempts+1 并指数退避（5s 起翻倍、封顶 300s，退避表在内存，
 * 重启后到期重投），累计失败达 8 次转 DEAD 死信，人工重放走
 * /api/integration/outbox/{id}/replay（attempts 清零回 PENDING）。
 */
@Slf4j
@Component
public class OutboxPublisher {
    static final int BATCH_LIMIT = 50;
    static final int MAX_ATTEMPTS = 8;
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final TmsMapper mapper;
    private final TmsProperties properties;
    private final ObjectProvider<KafkaTemplate<String, String>> kafkaTemplate;
    /** eventId -> 下次可投递时刻（毫秒），退避封顶见 nextDelayMillis。 */
    private final Map<String, Long> nextAttemptAt = new ConcurrentHashMap<>();
    public OutboxPublisher(TmsMapper mapper, TmsProperties properties,
                           ObjectProvider<KafkaTemplate<String, String>> kafkaTemplate) {
        this.mapper = mapper; this.properties = properties; this.kafkaTemplate = kafkaTemplate;
    }

    /** 退避毫秒：5s 起按 attempts 翻倍，封顶 300s。 */
    static long nextDelayMillis(int attempts) {
        return Math.min(5000L << Math.min(Math.max(attempts, 0), 6), 300_000L);
    }

    @Scheduled(fixedDelay = 10000)
    public void publishPending() {
        if (!properties.getKafka().isEnabled()) return; // 关时只落库，见 OutboxService
        KafkaTemplate<String, String> template = kafkaTemplate.getIfAvailable();
        if (template == null) return;
        List<Map<String, Object>> pending = mapper.pendingOutbox();
        if (pending.size() > BATCH_LIMIT) pending = pending.subList(0, BATCH_LIMIT);
        long now = System.currentTimeMillis();
        for (Map<String, Object> row : pending) {
            String eventId = R.str(row, "eventId");
            Long due = nextAttemptAt.get(eventId);
            if (due != null && due > now) continue; // 退避未到期，本轮跳过
            Map<String, Object> upd = new LinkedHashMap<>(row);
            try {
                template.send(R.str(row, "topic"), R.str(row, "aggregateId"),
                        R.str(row, "payloadJson")).get();
                upd.put("status", "SENT");
                upd.put("sentAt", LocalDateTime.now().format(TS));
                nextAttemptAt.remove(eventId);
            } catch (Exception e) {
                int attempts = R.int0(row, "attempts") + 1;
                log.warn("Outbox 投递失败 eventId={} attempts={} err={}",
                        eventId, attempts, e.getMessage());
                upd.put("attempts", attempts);
                if (attempts >= MAX_ATTEMPTS) {
                    upd.put("status", "DEAD"); // 死信：不再自动投递，人工重放
                    nextAttemptAt.remove(eventId);
                } else {
                    nextAttemptAt.put(eventId, now + nextDelayMillis(attempts));
                }
            }
            mapper.updateOutbox(upd);
        }
    }
}
