package com.nexora.organization.domain.event;

import java.time.Instant;

/**
 * 部门停用事件。
 *
 * <p>订阅方：M05 Audit、M03 IAM（部门级数据范围需同步）。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param departmentId   部门标识
 * @param reason         停用原因
 * @param occurredAt     发生时间
 */
public record DepartmentDisabledEvent(
        long tenantId, long organizationId, long departmentId, String reason, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param departmentId   部门标识
     * @param reason         停用原因
     * @return 部门停用事件
     */
    public static DepartmentDisabledEvent of(
            long tenantId, long organizationId, long departmentId, String reason) {
        return new DepartmentDisabledEvent(
                tenantId, organizationId, departmentId, reason, Instant.now());
    }
}
