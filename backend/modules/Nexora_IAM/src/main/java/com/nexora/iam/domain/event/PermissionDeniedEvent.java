package com.nexora.iam.domain.event;

import java.time.Instant;

/**
 * 权限判定失败事件。
 *
 * <p>本模块<strong>最高频</strong>的事件（每个被拒绝的请求一条），订阅方：M05 Audit。
 * 载荷刻意最小化：只带租户、用户、权限点与时间，
 * <strong>不带请求体</strong>（可能含敏感数据，{@code 06-event-contract.md} §2.4）。
 *
 * <p>埋点只有一处：{@code PermissionCheckerImpl.require}
 * （{@code 05-permission-matrix.md} §7）。业务模块不重复实现，
 * 避免「同一规则两套实现」。
 *
 * @param tenantId   租户标识
 * @param userId     用户标识；未登录时为 {@code null}
 * @param permission 被拒绝的权限点
 * @param occurredAt 发生时间
 */
public record PermissionDeniedEvent(
        Long tenantId, Long userId, String permission, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId   租户标识，可为 {@code null}
     * @param userId     用户标识，可为 {@code null}
     * @param permission 被拒绝的权限点
     * @return 权限拒绝事件
     */
    public static PermissionDeniedEvent of(Long tenantId, Long userId, String permission) {
        return new PermissionDeniedEvent(tenantId, userId, permission, Instant.now());
    }
}
