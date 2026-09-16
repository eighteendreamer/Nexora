package com.nexora.iam.adapter.input.web.dto;

import com.nexora.iam.application.query.EffectiveRoleView;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.UserRole;

/**
 * 角色摘要响应。
 *
 * @param code    角色编码
 * @param scope   作用域
 * @param scopeId 作用域标识
 */
public record RoleBriefResponse(String code, String scope, long scopeId) {

    /**
     * 由生效角色读模型转换。
     *
     * @param view 生效角色读模型
     * @return 角色摘要
     */
    public static RoleBriefResponse from(EffectiveRoleView view) {
        return new RoleBriefResponse(view.code(), view.scope(), view.scopeId());
    }

    /**
     * 由角色聚合转换（无分配上下文时使用，作用域标识取角色归属租户）。
     *
     * @param role 角色聚合
     * @return 角色摘要
     */
    public static RoleBriefResponse from(Role role) {
        return new RoleBriefResponse(
                role.getCode().value(), role.getScope().name(), role.getTenantId());
    }

    /**
     * 由分配转换，作用域标识取分配上的值。
     *
     * @param assignment 分配
     * @param roleCode   角色编码
     * @return 角色摘要
     */
    public static RoleBriefResponse from(UserRole assignment, String roleCode) {
        return new RoleBriefResponse(
                roleCode, assignment.scopeType().name(), assignment.scopeId());
    }
}
