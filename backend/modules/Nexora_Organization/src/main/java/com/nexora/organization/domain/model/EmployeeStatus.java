package com.nexora.organization.domain.model;

/**
 * 员工状态。
 *
 * <p>对应 {@code 02-domain-model.md} §6.2 状态机：
 * <pre>
 *              onboard()                resign()
 *   PENDING ──────────────► ACTIVE ──────────────► RESIGNED（终态）
 *                              │  ▲
 *                     disable()│  │enable()
 *                              ▼  │
 *                           DISABLED ──resign()──► RESIGNED（终态）
 * </pre>
 *
 * <p>{@link #RESIGNED} 是<strong>终态</strong>：员工回流应当新建档案，
 * 而不是把离职状态改回在职——否则「离职-复职-再离职」的历史会被覆盖。
 *
 * <p>{@link #PENDING} 的用途：邀请已发出但对方尚未接受，档案处于待入职状态，
 * 使 HR 可以提前录入信息。
 */
public enum EmployeeStatus {

    /** 待入职（档案已建，账号尚未建立）。 */
    PENDING,

    /** 在职。 */
    ACTIVE,

    /** 已离职，终态，拒绝所有变更。 */
    RESIGNED,

    /** 已禁用。 */
    DISABLED
}
