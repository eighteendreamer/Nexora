package com.nexora.organization.domain.model;

/**
 * 岗位状态。
 *
 * <p>岗位是 HR 概念（「高级后端工程师」），与 M03 IAM 的权限角色是两回事，
 * 两者不建立强制映射（设计决策 D11）。
 */
public enum PositionStatus {

    /** 正常可用。 */
    ACTIVE,

    /** 已停用。 */
    DISABLED
}
