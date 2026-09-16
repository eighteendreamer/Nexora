package com.nexora.iam.application.query;

import com.nexora.iam.domain.model.User;
import java.util.List;
import java.util.Set;

/**
 * 登录成功结果。
 *
 * <p>对应 {@code 04-api-contract.md} §2.1：令牌 + 用户 + 角色 + 有效权限集合。
 * 前端据此做按钮显隐——但这只是体验优化，<strong>真正的拦截在后端</strong>
 * （{@code 07-ui-pages.md} §6）。
 *
 * <p>{@code token} 是唯一一次在响应里出现的凭据，且它本身不是秘密的派生
 * （服务端可随时失效），与密码不同；密码与其散列任何情况下都不出现在这里。
 *
 * @param token       会话令牌
 * @param tokenName   令牌请求头名称
 * @param expiresIn   有效期秒数
 * @param user        账号聚合
 * @param roleCodes   生效角色编码
 * @param permissions 有效权限点编码集合
 */
public record LoginResult(
        String token,
        String tokenName,
        long expiresIn,
        User user,
        List<String> roleCodes,
        Set<String> permissions) {

    public LoginResult {
        roleCodes = roleCodes == null ? List.of() : List.copyOf(roleCodes);
        permissions = permissions == null ? Set.of() : Set.copyOf(permissions);
    }
}
