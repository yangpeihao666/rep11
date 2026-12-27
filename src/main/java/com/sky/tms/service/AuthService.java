package com.sky.tms.service;

import com.sky.tms.common.*;
import com.sky.tms.config.JwtUtil;
import com.sky.tms.mapper.TmsMapper;
import org.springframework.stereotype.Service;

import java.util.Map;

/** 本地账密登录：PBKDF2 校验（同 HR），成功签发本地 JWT。OIDC 路径见拦截器。 */
@Service
public class AuthService {
    private final TmsMapper mapper;
    private final JwtUtil jwtUtil;
    public AuthService(TmsMapper mapper, JwtUtil jwtUtil) { this.mapper = mapper; this.jwtUtil = jwtUtil; }

    /** 契约：POST /api/auth/login -> {token, role, name}（另带 username/driverId 便于前端）。 */
    public Map<String, Object> login(Map<String, Object> body) {
        String username = R.requireText(body, "username", "用户名");
        String password = R.str(body, "password");
        Map<String, Object> user = mapper.userByUsername(username);
        // 用户不存在与密码错误同提示，防账号枚举
        if (user == null || !PasswordHasher.matches(password, R.str(user, "passwordHash"))) {
            throw new BizException("用户名或密码错误");
        }
        if (R.int0(user, "status") != 1) throw new BizException("账号已停用，请联系管理员");
        CurrentUser cu = new CurrentUser(R.lng(user, "id"), username, R.str(user, "name"),
                R.str(user, "role"), R.lng(user, "driverId"));
        return R.of("token", jwtUtil.createToken(cu), "role", cu.getRole(), "name", cu.getName(),
                "username", cu.getUsername(), "driverId", cu.getDriverId());
    }

    public Map<String, Object> me() {
        CurrentUser u = CurrentUser.get();
        return R.of("id", u.getUserId(), "username", u.getUsername(), "name", u.getName(),
                "role", u.getRole(), "driverId", u.getDriverId());
    }
}
