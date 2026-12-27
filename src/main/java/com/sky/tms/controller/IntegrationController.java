package com.sky.tms.controller;

import com.sky.tms.common.Permissions;
import com.sky.tms.common.R;
import com.sky.tms.common.RequirePermission;
import com.sky.tms.common.Result;
import com.sky.tms.service.IntegrationService;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/** 集成模拟/Outbox/异常队列（Kafka 关闭时用 simulate 走同一处理链联调）。 */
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
                ? (Map<String, Object>) payload : Collections.emptyMap();
        return Result.success(service.handle(R.str(body, "topic"), R.str(body, "eventType"), payloadMap));
    }

    @GetMapping("/outbox")
    @RequirePermission(Permissions.INTEGRATION_READ)
    public Result<List<Map<String, Object>>> outbox() { return Result.success(service.outbox()); }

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
}
