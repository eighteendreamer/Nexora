package com.nexora.organization.domain.event;

import java.time.Instant;

/**
 * 员工岗位变更事件。
 *
 * <p>订阅方：M05 Audit。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param employeeId     员工标识
 * @param oldPositionId  原岗位标识，原无岗位时为 {@code null}
 * @param newPositionId  新岗位标识，清除岗位时为 {@code null}
 * @param occurredAt     发生时间
 */
public record EmployeePositionChangedEvent(
        long tenantId,
        long organizationId,
        long employeeId,
        Long oldPositionId,
        Long newPositionId,
        Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param oldPositionId  原岗位标识
     * @param newPositionId  新岗位标识
     * @return 员工岗位变更事件
     */
    public static EmployeePositionChangedEvent of(
            long tenantId,
            long organizationId,
            long employeeId,
            Long oldPositionId,
            Long newPositionId) {
        return new EmployeePositionChangedEvent(
                tenantId, organizationId, employeeId, oldPositionId, newPositionId, Instant.now());
    }
}
