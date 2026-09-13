package com.nexora.organization.domain.event;

import java.time.Instant;

/**
 * 员工档案创建事件。
 *
 * <p>档案创建后初始状态为 {@code PENDING}（待入职）。订阅方：M05 Audit。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param employeeId     员工标识
 * @param employeeNo     工号
 * @param occurredAt     发生时间
 */
public record EmployeeCreatedEvent(
        long tenantId, long organizationId, long employeeId, String employeeNo, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param employeeNo     工号
     * @return 员工档案创建事件
     */
    public static EmployeeCreatedEvent of(
            long tenantId, long organizationId, long employeeId, String employeeNo) {
        return new EmployeeCreatedEvent(
                tenantId, organizationId, employeeId, employeeNo, Instant.now());
    }
}
