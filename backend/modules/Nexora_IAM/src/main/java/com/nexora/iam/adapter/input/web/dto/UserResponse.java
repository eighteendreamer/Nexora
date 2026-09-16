package com.nexora.iam.adapter.input.web.dto;

import com.nexora.iam.domain.model.User;
import java.time.Instant;

/**
 * 用户响应。
 *
 * <p><strong>刻意不含密码散列</strong>——任何响应都不得回显凭据材料。
 *
 * @param id             用户标识
 * @param username       登录名
 * @param displayName    显示名
 * @param email          邮箱，可空
 * @param phone          手机号，可空
 * @param status         状态
 * @param failedAttempts 连续登录失败次数
 * @param lockedUntil    锁定到期时间，可空
 * @param lastLoginAt    最近登录时间，可空
 * @param createdAt      创建时间
 * @param updatedAt      更新时间
 */
public record UserResponse(
        long id,
        String username,
        String displayName,
        String email,
        String phone,
        String status,
        int failedAttempts,
        Instant lockedUntil,
        Instant lastLoginAt,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 由账号聚合转换。
     *
     * @param user 账号聚合
     * @return 响应 DTO
     */
    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getUsername().value(),
                user.getDisplayName().value(),
                user.getEmail() == null ? null : user.getEmail().value(),
                user.getPhone() == null ? null : user.getPhone().value(),
                user.getStatus().name(),
                user.getFailedAttempts(),
                user.getLockedUntil(),
                user.getLastLoginAt(),
                user.getCreatedAt(),
                user.getUpdatedAt());
    }
}
