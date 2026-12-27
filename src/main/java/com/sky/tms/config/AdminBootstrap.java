package com.sky.tms.config;

import com.sky.tms.common.CurrentUser;
import com.sky.tms.common.PasswordHasher;
import com.sky.tms.common.R;
import com.sky.tms.mapper.TmsMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 首次启动初始化管理员：仅当库中无 ADMIN 角色且 TMS_ADMIN_USERNAME/PASSWORD 都设置时创建。
 * 已有管理员（种子/正式）时不重复建、不覆盖密码——上线改密走人工，不靠重启重置。
 */
@Slf4j
@Component
public class AdminBootstrap implements ApplicationRunner {
    private final TmsMapper mapper;
    private final TmsProperties properties;
    public AdminBootstrap(TmsMapper mapper, TmsProperties properties) {
        this.mapper = mapper; this.properties = properties;
    }
    @Override
    public void run(ApplicationArguments args) {
        String username = properties.getAdminBootstrap().getUsername();
        String password = properties.getAdminBootstrap().getPassword();
        if (username == null || username.trim().isEmpty()
                || password == null || password.isEmpty()) return;
        if (mapper.countByRole(CurrentUser.ROLE_ADMIN) > 0) return;
        if (mapper.userByUsername(username.trim()) != null) return;
        mapper.insertUser(R.of("id", mapper.nextId(), "username", username.trim(),
                "passwordHash", PasswordHasher.hash(password), "name", "系统管理员",
                "role", CurrentUser.ROLE_ADMIN, "driverId", null, "status", 1));
        log.info("已初始化 TMS 管理员账号 {}", username.trim());
    }
}
