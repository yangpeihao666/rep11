package com.sky.tms.common;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 当前登录用户（JWT/OIDC 拦截器解析后放 ThreadLocal）。
 * 单角色：ADMIN 管理员 / DISPATCHER 调度 / DRIVER 司机 / READONLY 只读。
 * driverId 是数据范围锚点：司机只看本人任务，服务层强制校验（见 ScopeGuard），不只靠前端菜单。
 */
@Data
@AllArgsConstructor
public class CurrentUser {
    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_DISPATCHER = "DISPATCHER";
    public static final String ROLE_DRIVER = "DRIVER";
    public static final String ROLE_READONLY = "READONLY";

    private Long userId;
    private String username;
    private String name;
    private String role;
    /** 关联司机档案 id（司机账号有，其余为 null）。 */
    private Long driverId;

    private static final ThreadLocal<CurrentUser> HOLDER = new ThreadLocal<>();
    public static void set(CurrentUser u) { HOLDER.set(u); }
    public static CurrentUser get() {
        CurrentUser u = HOLDER.get();
        if (u == null) throw new BizException("未登录或登录已过期");
        return u;
    }
    public static void clear() { HOLDER.remove(); }
    public boolean isAdmin() { return ROLE_ADMIN.equals(role); }
    public boolean isDispatcher() { return ROLE_DISPATCHER.equals(role); }
    public boolean isDriver() { return ROLE_DRIVER.equals(role); }
    public boolean isReadonly() { return ROLE_READONLY.equals(role); }
}
