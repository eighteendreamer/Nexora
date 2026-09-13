package com.nexora.organization.domain.event;

import java.time.Instant;

/**
 * 部门移动事件。
 *
 * <p>这是<strong>影响面最大</strong>的部门事件：部门级数据范围依赖 {@code path} 前缀，
 * 移动后子树内所有成员的可视范围都会变化，M03 IAM 必须据此重建相关缓存
 * （{@code 06-event-contract.md} §2.2）。订阅方：M05 Audit、M03 IAM。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param departmentId   部门标识
 * @param oldParentId    原上级部门标识，原为根部门时为 {@code null}
 * @param newParentId    新上级部门标识，移动到根层级时为 {@code null}
 * @param occurredAt     发生时间
 */
public record DepartmentMovedEvent(
        long tenantId,
        long organizationId,
        long departmentId,
        Long oldParentId,
        Long newParentId,
        Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param departmentId   部门标识
     * @param oldParentId    原上级部门标识
     * @param newParentId    新上级部门标识
     * @return 部门移动事件
     */
    public static DepartmentMovedEvent of(
            long tenantId,
            long organizationId,
            long departmentId,
            Long oldParentId,
            Long newParentId) {
        return new DepartmentMovedEvent(
                tenantId, organizationId, departmentId, oldParentId, newParentId, Instant.now());
    }
}
