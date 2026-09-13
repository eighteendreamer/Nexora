package com.nexora.organization.domain.model;

/**
 * 员工归属关系的变更动作。
 *
 * <p>对应 {@code 06-event-contract.md} §2.5：{@code EmployeeDepartmentChangedEvent}
 * 与 {@code EmployeeTeamChangedEvent} 共用本枚举作为 {@code action} 载荷。
 */
public enum RelationChangeAction {

    /** 新增归属。 */
    ADD,

    /** 移除归属。 */
    REMOVE,

    /** 设为主部门（仅员工-部门关系使用）。 */
    SET_PRIMARY
}
