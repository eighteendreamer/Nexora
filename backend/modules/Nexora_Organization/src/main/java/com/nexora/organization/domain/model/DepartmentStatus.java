package com.nexora.organization.domain.model;

/**
 * 部门状态。
 *
 * <p>停用不删除记录，只改状态——历史归属关系必须可追溯
 * （{@code 03-database-design.md} §2 通用约定：不使用逻辑删除，用 status 表达停用）。
 */
public enum DepartmentStatus {

    /** 正常可用。 */
    ACTIVE,

    /** 已停用。 */
    DISABLED
}
