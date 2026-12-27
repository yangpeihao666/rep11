package com.sky.tms.controller;

import com.sky.tms.common.Result;
import com.sky.tms.service.AuthService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 登录/当前用户。login 在 WebConfig 放行，me 须带 token。 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService service;
    public AuthController(AuthService service) { this.service = service; }
    @PostMapping("/login")
    public Result<Map<String, Object>> login(@RequestBody Map<String, Object> body) {
        return Result.success(service.login(body));
    }
    @GetMapping("/me")
    public Result<Map<String, Object>> me() { return Result.success(service.me()); }
}
