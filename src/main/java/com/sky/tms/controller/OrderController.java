package com.sky.tms.controller;

import com.sky.tms.common.Permissions;
import com.sky.tms.common.RequirePermission;
import com.sky.tms.common.Result;
import com.sky.tms.service.OrderService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 配送单：列表（date/status/storeCode 可选过滤，直接数组）+ 手工建单。 */
@RestController
@RequestMapping("/api/orders")
public class OrderController {
    private final OrderService service;
    public OrderController(OrderService service) { this.service = service; }

    @GetMapping
    @RequirePermission(Permissions.ORDER_READ)
    public Result<List<Map<String, Object>>> list(
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String storeCode) {
        return Result.success(service.list(date, status, storeCode));
    }

    @PostMapping
    @RequirePermission(Permissions.ORDER_WRITE)
    public Result<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        return Result.success(service.create(body));
    }
}
