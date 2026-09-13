package com.nexora.organization.domain.event;

import java.time.Instant;

/**
 * 员工档案信息变更事件。
 *
 * <p>姓名、邮箱、手机号变更时发布。订阅方：M05 Audit。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param employeeId     员工标识
 * @param occurredAt     发生时间
 */
public record EmployeeProfileUpdatedEvent(
        long tenantId, long organizationId, long employeeId, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @return 员工档案信息变更事件
     */
    public static EmployeeProfileUpdatedEvent of(
            long tenantId, long organizationId, long employeeId) {
        return new EmployeeProfileUpdatedEvent(
                tenantId, organizationId, employeeId, Instant.now());
    }
}
