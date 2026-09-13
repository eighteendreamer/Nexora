package com.nexora.organization.domain.event;

import java.time.Instant;

/**
 * 部门负责人变更事件。
 *
 * <p>订阅方：M05 Audit、M20 Notification。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param departmentId   部门标识
 * @param oldLeaderId    原负责人标识，原无负责人时为 {@code null}
 * @param newLeaderId    新负责人标识，清除负责人时为 {@code null}
 * @param occurredAt     发生时间
 */
public record DepartmentLeaderChangedEvent(
        long tenantId,
        long organizationId,
        long departmentId,
        Long oldLeaderId,
        Long newLeaderId,
        Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param departmentId   部门标识
     * @param oldLeaderId    原负责人标识
     * @param newLeaderId    新负责人标识
     * @return 部门负责人变更事件
     */
    public static DepartmentLeaderChangedEvent of(
            long tenantId,
            long organizationId,
            long departmentId,
            Long oldLeaderId,
            Long newLeaderId) {
        return new DepartmentLeaderChangedEvent(
                tenantId, organizationId, departmentId, oldLeaderId, newLeaderId, Instant.now());
    }
}
