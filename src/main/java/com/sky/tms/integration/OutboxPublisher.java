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
import java.util.Map;

/**
 * Outbox 发布器：定时扫 PENDING 投递 delivery-events。
 * Kafka 关闭（默认）只落库不发送、不改状态；开启后发送成功标 SENT，失败 attempts+1 下轮重试。
 */
@Slf4j
@Component
public class OutboxPublisher {
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final TmsMapper mapper;
    private final TmsProperties properties;
    private final ObjectProvider<KafkaTemplate<String, String>> kafkaTemplate;
    public OutboxPublisher(TmsMapper mapper, TmsProperties properties,
                           ObjectProvider<KafkaTemplate<String, String>> kafkaTemplate) {
        this.mapper = mapper; this.properties = properties; this.kafkaTemplate = kafkaTemplate;
    }
    @Scheduled(fixedDelay = 10000)
    public void publishPending() {
        if (!properties.getKafka().isEnabled()) return; // 关时只落库，见 OutboxService
        KafkaTemplate<String, String> template = kafkaTemplate.getIfAvailable();
        if (template == null) return;
        for (Map<String, Object> row : mapper.pendingOutbox()) {
            Map<String, Object> upd = new LinkedHashMap<>(row);
            try {
                template.send(R.str(row, "topic"), R.str(row, "aggregateId"),
                        R.str(row, "payloadJson")).get();
                upd.put("status", "SENT");
                upd.put("sentAt", LocalDateTime.now().format(TS));
            } catch (Exception e) {
                log.warn("Outbox 投递失败 eventId={} err={}", R.str(row, "eventId"), e.getMessage());
                upd.put("attempts", R.int0(row, "attempts") + 1);
            }
            mapper.updateOutbox(upd);
        }
    }
}
