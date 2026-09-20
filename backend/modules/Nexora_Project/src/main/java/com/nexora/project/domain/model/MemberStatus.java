package com.nexora.project.domain.model;

/**
 * 项目成员状态。
 *
 * <p>{@code INACTIVE} <strong>不删行</strong>（决策见 {@code 03-database-design.md} §3.4）：
 * 删掉成员行会让「他曾经在这个项目里」这件事消失，与 M05 的不可变思路一致；
 * 而重新加入时只需把状态改回 {@code ACTIVE}（复用同一行，满足
 * {@code uk_project_member (tenant_id, project_id, employee_id)}）。
 *
 * <p><strong>{@code INACTIVE} 成员不参与任何权限判定</strong>：项目角色只在
 * {@code ACTIVE} 时生效（领域不变式 4）。
 */
public enum MemberStatus {

    /** 在项目内。 */
    ACTIVE,

    /**
     * 已离开项目（离职回收 / 人工移除）。
     *
     * <p>此时 {@code leftAt} 必有值、{@code leftReason} 必有值——
     * 这条一致性由库层 CHECK 与应用层构造器双重保证。
     */
    INACTIVE
}
