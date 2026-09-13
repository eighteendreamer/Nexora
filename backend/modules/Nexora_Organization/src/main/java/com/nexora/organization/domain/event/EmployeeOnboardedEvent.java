package com.nexora.organization.domain.event;

import java.time.Instant;
import java.time.LocalDate;

/**
 * 员工入职事件。
 *
 * <p>状态由 {@code PENDING} 转为 {@code ACTIVE} 时发布。
 * 订阅方：M05 Audit、M20 Notification。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param employeeId     员工标识
 * @param hiredAt        入职日期
 * @param occurredAt     发生时间
 */
public record EmployeeOnboardedEvent(
        long tenantId,
        long organizationId,
        long employeeId,
        LocalDate hiredAt,
        Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param hiredAt        入职日期
     * @return 员工入职事件
     */
    public static EmployeeOnboardedEvent of(
            long tenantId, long organizationId, long employeeId, LocalDate hiredAt) {
        return new EmployeeOnboardedEvent(
                tenantId, organizationId, employeeId, hiredAt, Instant.now());
    }
}
