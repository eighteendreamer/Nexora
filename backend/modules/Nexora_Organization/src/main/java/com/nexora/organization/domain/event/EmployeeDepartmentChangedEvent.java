package com.nexora.organization.domain.event;

import com.nexora.organization.domain.model.RelationChangeAction;
import java.time.Instant;

/**
 * 员工部门归属变更事件。
 *
 * <p>{@code action} 取值为 {@code ADD} / {@code REMOVE} / {@code SET_PRIMARY}。
 * 订阅方：M03 IAM（数据范围变化）、M05 Audit。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param employeeId     员工标识
 * @param departmentId   部门标识
 * @param action         变更动作
 * @param occurredAt     发生时间
 */
public record EmployeeDepartmentChangedEvent(
        long tenantId,
        long organizationId,
        long employeeId,
        long departmentId,
        RelationChangeAction action,
        Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param departmentId   部门标识
     * @param action         变更动作
     * @return 员工部门归属变更事件
     */
    public static EmployeeDepartmentChangedEvent of(
            long tenantId,
            long organizationId,
            long employeeId,
            long departmentId,
            RelationChangeAction action) {
        return new EmployeeDepartmentChangedEvent(
                tenantId, organizationId, employeeId, departmentId, action, Instant.now());
    }
}
