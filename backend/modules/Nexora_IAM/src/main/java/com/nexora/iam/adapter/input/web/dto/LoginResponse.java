package com.nexora.iam.adapter.input.web.dto;

import com.nexora.iam.application.query.LoginResult;
import com.nexora.iam.domain.model.User;
import java.util.List;

/**
 * 登录响应。
 *
 * <p>对应 {@code 04-api-contract.md} §2.1：只回令牌、用户摘要、角色编码与有效权限集合。
 * <strong>绝不返回 {@code passwordHash}</strong>——这是本模块最重要的响应契约。
 *
 * @param token       会话令牌
 * @param tokenName   令牌请求头名称
 * @param expiresIn   有效期秒数
 * @param user        用户摘要
 * @param roles       生效角色编码
 * @param permissions 有效权限点编码
 */
public record LoginResponse(
        String token,
        String tokenName,
        long expiresIn,
        UserBriefResponse user,
        List<String> roles,
        List<String> permissions) {

    /**
     * 由登录结果转换。
     *
     * @param result 登录结果
     * @return 登录响应
     */
    public static LoginResponse from(LoginResult result) {
        User user = result.user();
        return new LoginResponse(
                result.token(),
                result.tokenName(),
                result.expiresIn(),
                new UserBriefResponse(
                        user.getId(), user.getUsername().value(), user.getDisplayName().value()),
                result.roleCodes(),
                List.copyOf(result.permissions()));
    }
}
