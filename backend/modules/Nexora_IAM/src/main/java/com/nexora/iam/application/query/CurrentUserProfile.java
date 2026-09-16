package com.nexora.iam.application.query;

import com.nexora.iam.domain.model.User;
import java.util.List;
import java.util.Set;

/**
 * 当前登录用户的引导信息读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §2.3：{@code GET /auth/me} 是前端启动时的
 * <strong>唯一引导接口</strong>，一次拿到身份、权限与可见菜单（决策 D26）。
 *
 * <p><strong>不含密码字段</strong>：{@link User} 只把散列暴露给内核认证路径，
 * 本读模型在转换响应时也不读取它。
 *
 * @param user        账号聚合
 * @param roles       生效角色（带分配上下文）
 * @param permissions 有效权限点编码集合
 * @param menus       可见菜单树（根节点列表）
 */
public record CurrentUserProfile(
        User user, List<EffectiveRoleView> roles, Set<String> permissions,
        List<MenuTreeNode> menus) {

    public CurrentUserProfile {
        roles = roles == null ? List.of() : List.copyOf(roles);
        permissions = permissions == null ? Set.of() : Set.copyOf(permissions);
        menus = menus == null ? List.of() : List.copyOf(menus);
    }
}
