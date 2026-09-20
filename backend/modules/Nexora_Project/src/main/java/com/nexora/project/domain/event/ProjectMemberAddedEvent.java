package com.nexora.project.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 项目成员加入事件。
 *
 * <p>预期订阅方：M20 通知。
 *
 * <p>{@code role} 用 {@code String} 而不是枚举（决策 D61）：M06 将来加一个角色值
 * 不应让 M20 编译失败。取值见 {@code ProjectRole}。
 *
 * @param tenantId   租户标识
 * @param projectId  项目标识
 * @param employeeId 员工标识
 * @param role       项目角色（{@code OWNER} / {@code MEMBER} / {@code VIEWER}）
 * @param occurredAt 事件发生时间
 */
public record ProjectMemberAddedEvent(
        long tenantId,
        long projectId,
        long employeeId,
        String role,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 角色或发生时间为空
     */
    public ProjectMemberAddedEvent {
        Objects.requireNonNull(role, "项目角色不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
