package com.sky.tms.common;

import java.util.Map;
import java.util.Objects;

/**
 * 数据范围隔离（后端强制，不信任前端传参）：
 * 司机只能看/操作分配给本人的计划任务（plan.driverId == 当前用户 driverId），
 * 调度/管理员不限；只读无任务权限（权限矩阵已拦，此处再兜底）。
 */
public final class ScopeGuard {
    private ScopeGuard() {}

    /** 校验当前用户可访问该计划（司机须为本人计划）。 */
    public static void requirePlanVisible(CurrentUser user, Map<String, Object> plan) {
        if (user.isDriver() && !Objects.equals(user.getDriverId(), R.lng(plan, "driverId"))) {
            throw new BizException("无权访问其他司机的配送任务");
        }
    }

    /** 司机任务列表的 driverId 过滤：司机强制本人，调度/管理员可用入参筛选（可空=全部）。 */
    public static Long taskDriverFilter(CurrentUser user, Long requestedDriverId) {
        if (user.isDriver()) return user.getDriverId();
        return requestedDriverId;
    }
}
