package com.nexora.organization.domain.event;

import java.time.Instant;

/**
 * 部门创建事件。
 *
 * <p>订阅方：M05 Audit。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param departmentId   部门标识
 * @param parentId       上级部门标识，根部门为 {@code null}
 * @param occurredAt     发生时间
 */
public record DepartmentCreatedEvent(
        long tenantId, long organizationId, long departmentId, Long parentId, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param departmentId   部门标识
     * @param parentId       上级部门标识，根部门为 {@code null}
     * @return 部门创建事件
     */
    public static DepartmentCreatedEvent of(
            long tenantId, long organizationId, long departmentId, Long parentId) {
        return new DepartmentCreatedEvent(
                tenantId, organizationId, departmentId, parentId, Instant.now());
    }
}
