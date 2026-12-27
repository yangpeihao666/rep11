package com.sky.tms.controller;

import com.sky.tms.common.Permissions;
import com.sky.tms.common.RequirePermission;
import com.sky.tms.common.Result;
import com.sky.tms.service.PlanService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 配送计划：列表/生成/手工调整/发布/配载清单/装车确认/发车。
 * 生成返回 {date, plans, unassignedOrderIds}；计划项带 stops 明细。
 */
@RestController
@RequestMapping("/api/plans")
public class PlanController {
    private final PlanService service;
    public PlanController(PlanService service) { this.service = service; }

    @GetMapping
    @RequirePermission(Permissions.PLAN_READ)
    public Result<List<Map<String, Object>>> list(
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String status) {
        return Result.success(service.list(date, status));
    }

    @PostMapping("/generate")
    @RequirePermission(Permissions.PLAN_WRITE)
    public Result<Map<String, Object>> generate(
            @RequestBody(required = false) Map<String, Object> body) {
        return Result.success(service.generate(body));
    }

    @PostMapping("/{id}/adjust")
    @RequirePermission(Permissions.PLAN_WRITE)
    public Result<Map<String, Object>> adjust(@PathVariable long id,
                                              @RequestBody Map<String, Object> body) {
        return Result.success(service.adjust(id, body));
    }

    @PostMapping("/{id}/publish")
    @RequirePermission(Permissions.PLAN_WRITE)
    public Result<Map<String, Object>> publish(@PathVariable long id) {
        return Result.success(service.publish(id));
    }

    @GetMapping("/{id}/loading-list")
    @RequirePermission(Permissions.PLAN_READ)
    public Result<Map<String, Object>> loadingList(@PathVariable long id) {
        return Result.success(service.loadingList(id));
    }

    @PostMapping("/{id}/load-confirm")
    @RequirePermission(Permissions.LOADING_WRITE)
    public Result<Map<String, Object>> loadConfirm(@PathVariable long id) {
        return Result.success(service.loadConfirm(id));
    }

    @PostMapping("/{id}/depart")
    @RequirePermission(Permissions.LOADING_WRITE)
    public Result<Map<String, Object>> depart(@PathVariable long id,
                                              @RequestBody Map<String, Object> body) {
        return Result.success(service.depart(id, body));
    }
}
