package com.sky.tms.controller;

import com.sky.tms.common.Permissions;
import com.sky.tms.common.R;
import com.sky.tms.common.RequirePermission;
import com.sky.tms.common.Result;
import com.sky.tms.service.IntegrationService;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 集成模拟/Outbox/异常队列/健康（Kafka 关闭时用 simulate 走同一处理链联调）。
 * simulate 兼容两种形态：{topic,eventType,payload:{...}} 与统一信封
 * {topic,eventId,contractVersion,eventType,aggregateId,aggregateVersion,payload}，
 * 信封顶层字段优先注入 payload；缺 eventId 拒绝进异常（禁止随机派生）。
 */
@RestController
@RequestMapping("/api/integration")
public class IntegrationController {
    private final IntegrationService service;
    public IntegrationController(IntegrationService service) { this.service = service; }

    @PostMapping("/simulate")
    @RequirePermission(Permissions.INTEGRATION_WRITE)
    @SuppressWarnings("unchecked")
    public Result<Map<String, Object>> simulate(@RequestBody Map<String, Object> body) {
        Object payload = body.get("payload");
        Map<String, Object> payloadMap = payload instanceof Map
                ? new HashMap<>((Map<String, Object>) payload) : new HashMap<>();
        for (String k : new String[]{"eventId", "contractVersion", "aggregateId",
                "aggregateVersion", "correctionOf", "occurredAt"}) {
            if (body.get(k) != null) payloadMap.put(k, body.get(k));
        }
        String eventType = R.str(body, "eventType");
        if (eventType == null) eventType = R.str(payloadMap, "eventType");
        return Result.success(service.handle(R.str(body, "topic"), eventType, payloadMap));
    }

    @GetMapping("/outbox")
    @RequirePermission(Permissions.INTEGRATION_READ)
    public Result<List<Map<String, Object>>> outbox() { return Result.success(service.outbox()); }

    /** Outbox 死信/积压重放：attempts 清零回 PENDING。 */
    @PostMapping("/outbox/{id}/replay")
    @RequirePermission(Permissions.INTEGRATION_WRITE)
    public Result<Map<String, Object>> replayOutbox(@PathVariable long id) {
        return Result.success(service.replayOutbox(id));
    }

    @GetMapping("/exceptions")
    @RequirePermission(Permissions.INTEGRATION_READ)
    public Result<List<Map<String, Object>>> exceptions() {
        return Result.success(service.exceptions());
    }

    @PostMapping("/exceptions/{id}/retry")
    @RequirePermission(Permissions.INTEGRATION_WRITE)
    public Result<Map<String, Object>> retry(@PathVariable long id) {
        return Result.success(service.retry(id));
    }

    @PostMapping("/exceptions/{id}/close")
    @RequirePermission(Permissions.INTEGRATION_WRITE)
    public Result<Map<String, Object>> close(@PathVariable long id) {
        return Result.success(service.closeException(id));
    }

    /** 集成健康：Outbox 积压/死信、异常 OPEN/DEAD 计数（有死信为 DEGRADED）。 */
    @GetMapping("/health")
    @RequirePermission(Permissions.INTEGRATION_READ)
    public Result<Map<String, Object>> health() { return Result.success(service.health()); }
}
