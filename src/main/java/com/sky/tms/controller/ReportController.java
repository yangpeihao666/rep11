package com.sky.tms.controller;

import com.sky.tms.common.Permissions;
import com.sky.tms.common.RequirePermission;
import com.sky.tms.common.Result;
import com.sky.tms.service.ReportService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 成本绩效：报表汇总 + 单趟成本关闭（幂等）。 */
@RestController
public class ReportController {
    private final ReportService service;
    public ReportController(ReportService service) { this.service = service; }

    @GetMapping("/api/reports/summary")
    @RequirePermission(Permissions.REPORT_READ)
    public Result<Map<String, Object>> summary(@RequestParam(required = false) String date) {
        return Result.success(service.summary(date));
    }

    @PostMapping("/api/costs/{planId}/close")
    @RequirePermission(Permissions.COST_CLOSE)
    public Result<Map<String, Object>> closeCost(@PathVariable long planId) {
        return Result.success(service.closeCost(planId));
    }
}
