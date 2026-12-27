package com.sky.tms.config;

import com.sky.tms.common.BizException;
import com.sky.tms.common.CurrentUser;
import com.sky.tms.common.R;
import com.sky.tms.mapper.TmsMapper;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * OIDC claims -> TMS 当前用户。口径（不扩大权限，同 HR）：
 * preferred_username 必须在 TMS 建档（未建档拒绝，不开虚拟用户——签收/异常审计须落到人）；
 * 本地停用拒绝；有效角色 = 本地角色 ∩ 令牌映射角色，为空拒绝并提示对齐。
 * driverId 取本地档案（范围隔离锚点不信任令牌自带声明）。
 */
@Component
public class OidcUserMapper {
    private final TmsMapper mapper;
    public OidcUserMapper(TmsMapper mapper) { this.mapper = mapper; }

    public CurrentUser toCurrentUser(OidcClaims claims) {
        String username = claims.getPreferredUsername();
        if (username == null) throw new BizException("统一登录凭证缺少 preferred_username，请联系管理员");
        Map<String, Object> local = mapper.userByUsername(username);
        if (local == null) throw new BizException("账号 " + username + " 未在物流配送系统建档，请联系管理员开通");
        if (R.int0(local, "status") != 1) throw new BizException("物流配送系统本地账号已停用，请联系管理员");
        List<String> tokenRoles = OidcRoleMapping.mapRoles(claims.getRoles());
        String effective = OidcRoleMapping.effectiveRole(R.str(local, "role"), tokenRoles);
        if (effective == null) {
            throw new BizException("统一登录角色与物流配送本地角色无交集（令牌映射=" + tokenRoles
                    + "，本地=" + R.str(local, "role") + "），请联系管理员对齐");
        }
        String name = R.str(local, "name");
        return new CurrentUser(R.lng(local, "id"), username,
                name != null ? name : claims.getName(), effective,
                R.lng(local, "driverId"));
    }
}
