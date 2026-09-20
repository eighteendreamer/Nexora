package com.nexora.project.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 项目成员角色变更事件。
 *
 * <p>预期订阅方：M20 通知。
 *
 * <p><strong>它同时是高危动作的载体</strong>：把 {@code OWNER} 降级为 {@code MEMBER}
 * 与「移除成员」的影响相同（都会收窄他的数据范围，他可能因此看不到项目里的历史内容），
 * 因此该动作在审计里是 {@code highRisk = true}。但它<strong>不要求二次确认</strong>
 * ——降级是可逆的，而移除后重新加入会丢掉 {@code joinedAt} 等历史。
 *
 * @param tenantId   租户标识
 * @param projectId  项目标识
 * @param employeeId 员工标识
 * @param oldRole    原角色
 * @param newRole    新角色
 * @param occurredAt 事件发生时间
 */
public record ProjectMemberRoleChangedEvent(
        long tenantId,
        long projectId,
        long employeeId,
        String oldRole,
        String newRole,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 角色或发生时间为空
     */
    public ProjectMemberRoleChangedEvent {
        Objects.requireNonNull(oldRole, "原角色不能为空");
        Objects.requireNonNull(newRole, "新角色不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
