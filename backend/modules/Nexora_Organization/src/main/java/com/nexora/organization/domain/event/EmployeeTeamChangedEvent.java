package com.nexora.organization.domain.event;

import com.nexora.organization.domain.model.RelationChangeAction;
import java.time.Instant;

/**
 * 员工团队归属变更事件。
 *
 * <p>{@code action} 取值为 {@code ADD} / {@code REMOVE}。订阅方：M05 Audit。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param employeeId     员工标识
 * @param teamId         团队标识
 * @param action         变更动作
 * @param occurredAt     发生时间
 */
public record EmployeeTeamChangedEvent(
        long tenantId,
        long organizationId,
        long employeeId,
        long teamId,
        RelationChangeAction action,
        Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param teamId         团队标识
     * @param action         变更动作
     * @return 员工团队归属变更事件
     */
    public static EmployeeTeamChangedEvent of(
            long tenantId,
            long organizationId,
            long employeeId,
            long teamId,
            RelationChangeAction action) {
        return new EmployeeTeamChangedEvent(
                tenantId, organizationId, employeeId, teamId, action, Instant.now());
    }
}
