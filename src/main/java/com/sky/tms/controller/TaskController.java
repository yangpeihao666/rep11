package com.sky.tms.controller;

import com.sky.tms.common.Permissions;
import com.sky.tms.common.RequirePermission;
import com.sky.tms.common.Result;
import com.sky.tms.service.TaskService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 司机任务与在途签收：任务列表（司机强制本人）/到店打卡/POD 签收/温度上报/异常上报。
 * 契约路径：GET /api/driver/tasks，POST /api/tasks/{id}/arrive|sign|temperature|exception。
 */
@RestController
public class TaskController {
    private final TaskService service;
    public TaskController(TaskService service) { this.service = service; }

    @GetMapping("/api/driver/tasks")
    @RequirePermission(Permissions.TASK_READ)
    public Result<List<Map<String, Object>>> tasks(
            @RequestParam(required = false) Long driverId,
            @RequestParam(required = false) String date) {
        return Result.success(service.tasks(driverId, date));
    }

    @PostMapping("/api/tasks/{id}/arrive")
    @RequirePermission(Permissions.TASK_WRITE)
    public Result<Map<String, Object>> arrive(@PathVariable long id) {
        return Result.success(service.arrive(id));
    }

    @PostMapping("/api/tasks/{id}/sign")
    @RequirePermission(Permissions.TASK_WRITE)
    public Result<Map<String, Object>> sign(@PathVariable long id,
                                            @RequestBody Map<String, Object> body) {
        return Result.success(service.sign(id, body));
    }

    @PostMapping("/api/tasks/{id}/temperature")
    @RequirePermission(Permissions.TASK_WRITE)
    public Result<Map<String, Object>> temperature(@PathVariable long id,
                                                   @RequestBody Map<String, Object> body) {
        return Result.success(service.temperature(id, body));
    }

    @PostMapping("/api/tasks/{id}/exception")
    @RequirePermission(Permissions.TASK_WRITE)
    public Result<Map<String, Object>> exception(@PathVariable long id,
                                                 @RequestBody Map<String, Object> body) {
        return Result.success(service.exception(id, body));
    }

    @GetMapping("/api/temperatures")
    @RequirePermission(Permissions.REPORT_READ)
    public Result<List<Map<String, Object>>> temperatures(
            @RequestParam(required = false) Long planId) {
        return Result.success(service.temperatures(planId));
    }
}
