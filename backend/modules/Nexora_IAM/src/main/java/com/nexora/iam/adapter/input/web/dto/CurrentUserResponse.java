package com.nexora.iam.adapter.input.web.dto;

import com.nexora.iam.application.query.CurrentUserProfile;
import java.util.List;

/**
 * 当前用户引导响应，对应 {@code GET /api/v1/iam/auth/me}。
 *
 * <p>前端启动时的<strong>唯一引导接口</strong>：一次拿到身份、权限与可见菜单
 * （{@code 04-api-contract.md} §2.3、决策 D26）。
 *
 * @param tenantId    当前会话绑定的租户标识（0 = 平台上下文）
 * @param user        用户档案
 * @param roles       生效角色摘要
 * @param permissions 有效权限点编码
 * @param menus       可见菜单树
 */
public record CurrentUserResponse(
        long tenantId,
        UserProfileResponse user,
        List<RoleBriefResponse> roles,
        List<String> permissions,
        List<MenuNodeResponse> menus) {

    /**
     * 由读模型转换。
     *
     * @param profile 当前用户读模型
     * @param tenantId 当前会话租户
     * @return 引导响应
     */
    public static CurrentUserResponse from(CurrentUserProfile profile, long tenantId) {
        return new CurrentUserResponse(
                tenantId,
                UserProfileResponse.from(profile.user()),
                profile.roles().stream().map(RoleBriefResponse::from).toList(),
                List.copyOf(profile.permissions()),
                profile.menus().stream().map(MenuNodeResponse::from).toList());
    }
}
