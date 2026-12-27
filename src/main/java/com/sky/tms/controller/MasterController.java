package com.sky.tms.controller;

import com.sky.tms.common.Permissions;
import com.sky.tms.common.RequirePermission;
import com.sky.tms.common.Result;
import com.sky.tms.service.MasterService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** 主数据查询（列表直接数组）：配送中心/门店配送点/车辆/司机/线路模板。 */
@RestController
@RequestMapping("/api/master")
public class MasterController {
    private final MasterService service;
    public MasterController(MasterService service) { this.service = service; }

    @GetMapping("/centers")
    @RequirePermission(Permissions.MASTER_READ)
    public Result<List<Map<String, Object>>> centers() { return Result.success(service.centers()); }

    @GetMapping("/stores")
    @RequirePermission(Permissions.MASTER_READ)
    public Result<List<Map<String, Object>>> stores() { return Result.success(service.stores()); }

    @GetMapping("/vehicles")
    @RequirePermission(Permissions.MASTER_READ)
    public Result<List<Map<String, Object>>> vehicles() { return Result.success(service.vehicles()); }

    @GetMapping("/drivers")
    @RequirePermission(Permissions.MASTER_READ)
    public Result<List<Map<String, Object>>> drivers() { return Result.success(service.drivers()); }

    @GetMapping("/route-templates")
    @RequirePermission(Permissions.MASTER_READ)
    public Result<List<Map<String, Object>>> routeTemplates() {
        return Result.success(service.routeTemplates());
    }
}
