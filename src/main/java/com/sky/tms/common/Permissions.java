package com.sky.tms.common;

import java.util.*;

/**
 * 角色 -> 权限码矩阵（代码内维护，可审计可单测，同 HR 口径）。
 * ADMIN 全量 / DISPATCHER 调度全流程（主数据只读）/ DRIVER 仅本人任务执行 /
 * READONLY 只读主数据、配送单、计划、报表。权限后端强制；数据范围（司机本人）见 ScopeGuard。
 */
public final class Permissions {
    public static final String MASTER_READ = "master:read";
    public static final String MASTER_WRITE = "master:write";
    public static final String ORDER_READ = "order:read";
    public static final String ORDER_WRITE = "order:write";
    public static final String PLAN_READ = "plan:read";
    public static final String PLAN_WRITE = "plan:write";
    public static final String LOADING_WRITE = "loading:write";
    public static final String TASK_READ = "task:read";
    public static final String TASK_WRITE = "task:write";
    public static final String REPORT_READ = "report:read";
    public static final String COST_CLOSE = "cost:close";
    public static final String INTEGRATION_READ = "integration:read";
    public static final String INTEGRATION_WRITE = "integration:write";

    private static final Map<String, Set<String>> ROLE_PERMISSIONS = new HashMap<>();
    static {
        Set<String> all = new HashSet<>(Arrays.asList(MASTER_READ, MASTER_WRITE, ORDER_READ,
                ORDER_WRITE, PLAN_READ, PLAN_WRITE, LOADING_WRITE, TASK_READ, TASK_WRITE,
                REPORT_READ, COST_CLOSE, INTEGRATION_READ, INTEGRATION_WRITE));
        ROLE_PERMISSIONS.put(CurrentUser.ROLE_ADMIN, all);
        // 调度：计划/装车/成本/集成全流程；主数据维护是管理员职责，调度只读
        ROLE_PERMISSIONS.put(CurrentUser.ROLE_DISPATCHER, new HashSet<>(Arrays.asList(MASTER_READ,
                ORDER_READ, ORDER_WRITE, PLAN_READ, PLAN_WRITE, LOADING_WRITE, TASK_READ,
                TASK_WRITE, REPORT_READ, COST_CLOSE, INTEGRATION_READ, INTEGRATION_WRITE)));
        // 司机：只看主数据（门店/车辆参考）与本人任务执行，不看配送单全量/计划/报表
        ROLE_PERMISSIONS.put(CurrentUser.ROLE_DRIVER, new HashSet<>(Arrays.asList(MASTER_READ,
                TASK_READ, TASK_WRITE)));
        ROLE_PERMISSIONS.put(CurrentUser.ROLE_READONLY, new HashSet<>(Arrays.asList(MASTER_READ,
                ORDER_READ, PLAN_READ, REPORT_READ)));
    }
    private Permissions() {}
    public static boolean has(String role, String permission) {
        Set<String> s = role == null ? null : ROLE_PERMISSIONS.get(role);
        return s != null && s.contains(permission);
    }
}
