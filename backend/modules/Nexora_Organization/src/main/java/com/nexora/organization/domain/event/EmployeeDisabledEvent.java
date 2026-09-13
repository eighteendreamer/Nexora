package com.nexora.organization.domain.event;

import java.time.Instant;

/**
 * 员工禁用事件。
 *
 * <p>订阅方：M03 IAM（停用账号）、M05 Audit。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param employeeId     员工标识
 * @param reason         禁用原因
 * @param occurredAt     发生时间
 */
public record EmployeeDisabledEvent(
        long tenantId, long organizationId, long employeeId, String reason, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param reason         禁用原因
     * @return 员工禁用事件
     */
    public static EmployeeDisabledEvent of(
            long tenantId, long organizationId, long employeeId, String reason) {
        return new EmployeeDisabledEvent(
                tenantId, organizationId, employeeId, reason, Instant.now());
    }
}
