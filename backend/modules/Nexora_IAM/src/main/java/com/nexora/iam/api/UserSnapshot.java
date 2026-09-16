package com.nexora.iam.api;

import java.time.Instant;

/**
 * 用户账号只读快照。
 *
 * <p>模块对外暴露的<strong>唯一</strong>用户数据形态。刻意不是领域实体：
 * 实施文档 §4.2 要求模块间只通过 Public API 通信，直接暴露实体会让调用方
 * 依赖本模块的内部模型。
 *
 * <p><strong>不含任何密码字段</strong>：既没有明文，也没有散列
 * （{@code 04-api-contract.md} §7 凭据禁令）。
 *
 * @param id          用户标识
 * @param tenantId    所属租户标识
 * @param username    登录名
 * @param displayName 显示名
 * @param email       邮箱，可为 {@code null}
 * @param phone       手机号，可为 {@code null}
 * @param status      状态
 * @param active      当前是否可用（非 DISABLED 且未被有效锁定）
 * @param lastLoginAt 最近登录时间，可为 {@code null}
 */
public record UserSnapshot(
        long id,
        long tenantId,
        String username,
        String displayName,
        String email,
        String phone,
        String status,
        boolean active,
        Instant lastLoginAt) {
}
