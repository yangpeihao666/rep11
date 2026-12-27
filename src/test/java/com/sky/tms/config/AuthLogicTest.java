package com.sky.tms.config;

import com.sky.tms.common.CurrentUser;
import com.sky.tms.common.Permissions;
import com.sky.tms.common.ScopeGuard;
import com.sky.tms.common.BizException;
import com.sky.tms.common.R;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** 权限矩阵、OIDC 角色映射、司机数据范围隔离。 */
class AuthLogicTest {

    @Test
    void permissionMatrix() {
        assertTrue(Permissions.has("ADMIN", Permissions.MASTER_WRITE));
        assertTrue(Permissions.has("DISPATCHER", Permissions.PLAN_WRITE));
        assertFalse(Permissions.has("DISPATCHER", Permissions.MASTER_WRITE));
        assertTrue(Permissions.has("DRIVER", Permissions.TASK_WRITE));
        assertFalse(Permissions.has("DRIVER", Permissions.PLAN_READ)); // 司机不看计划全量
        assertFalse(Permissions.has("DRIVER", Permissions.ORDER_READ));
        assertTrue(Permissions.has("READONLY", Permissions.REPORT_READ));
        assertFalse(Permissions.has("READONLY", Permissions.PLAN_WRITE));
        assertFalse(Permissions.has("READONLY", Permissions.TASK_WRITE));
        assertFalse(Permissions.has(null, Permissions.PLAN_READ));
    }

    @Test
    void oidcRoleMappingIntersection() {
        List<String> mapped = OidcRoleMapping.mapRoles(
                new HashSet<>(Arrays.asList("dispatcher", "unknown-role")));
        assertEquals(Collections.singletonList("DISPATCHER"), mapped);
        assertEquals("DISPATCHER", OidcRoleMapping.effectiveRole("DISPATCHER", mapped));
        assertNull(OidcRoleMapping.effectiveRole("ADMIN", mapped)); // 令牌无此角色不扩权
    }

    @Test
    void driverScopeGuard() {
        CurrentUser driver = new CurrentUser(3L, "driver1", "司机田中", "DRIVER", 11L);
        Map<String, Object> ownPlan = R.of("id", 71L, "driverId", 11L);
        Map<String, Object> otherPlan = R.of("id", 72L, "driverId", 12L);
        ScopeGuard.requirePlanVisible(driver, ownPlan); // 本人不抛
        assertThrows(BizException.class, () -> ScopeGuard.requirePlanVisible(driver, otherPlan));
        // 司机任务过滤强制本人，入参传别人也无效
        assertEquals(11L, ScopeGuard.taskDriverFilter(driver, 12L));
        CurrentUser dispatcher = new CurrentUser(2L, "dispatcher", "调度", "DISPATCHER", null);
        assertEquals(12L, ScopeGuard.taskDriverFilter(dispatcher, 12L));
        assertNull(ScopeGuard.taskDriverFilter(dispatcher, null));
    }
}
