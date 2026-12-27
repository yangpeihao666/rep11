package com.sky.tms.controller;

import com.sky.tms.common.Result;
import com.sky.tms.service.PortalService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 门户待办汇总（按当前用户角色范围统计）。 */
@RestController
@RequestMapping("/api/portal")
public class PortalController {
    private final PortalService service;
    public PortalController(PortalService service) { this.service = service; }
    @GetMapping("/todos")
    public Result<Map<String, Object>> todos() { return Result.success(service.todos()); }
}
