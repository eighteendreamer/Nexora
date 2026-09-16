package com.nexora.iam.adapter.input.web.dto;

import com.nexora.iam.domain.model.User;

/**
 * 当前用户档案响应。
 *
 * @param id          用户标识
 * @param username    登录名
 * @param displayName 显示名
 * @param status      状态
 */
public record UserProfileResponse(long id, String username, String displayName, String status) {

    /**
     * 由账号聚合转换。
     *
     * @param user 账号聚合
     * @return 档案响应
     */
    public static UserProfileResponse from(User user) {
        return new UserProfileResponse(
                user.getId(),
                user.getUsername().value(),
                user.getDisplayName().value(),
                user.getStatus().name());
    }
}
