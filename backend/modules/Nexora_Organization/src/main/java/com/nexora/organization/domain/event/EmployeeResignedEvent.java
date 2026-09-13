package com.nexora.organization.domain.event;

import java.time.Instant;
import java.time.LocalDate;

/**
 * 员工离职事件。
 *
 * <p>这是<strong>连锁反应最多</strong>的事件：M03 IAM 停用账号、M06 Project 回收项目
 * 成员身份、M05 Audit 留痕、M20 Notification 通知。若某一步失败需人工介入补齐——
 * 这是有意的，离职的连锁动作不应被静默吞掉（{@code 06-event-contract.md} §2.4）。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param employeeId     员工标识
 * @param resignedAt     离职日期
 * @param reason         离职原因
 * @param occurredAt     发生时间
 */
public record EmployeeResignedEvent(
        long tenantId,
        long organizationId,
        long employeeId,
        LocalDate resignedAt,
        String reason,
        Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param resignedAt     离职日期
     * @param reason         离职原因
     * @return 员工离职事件
     */
    public static EmployeeResignedEvent of(
            long tenantId,
            long organizationId,
            long employeeId,
            LocalDate resignedAt,
            String reason) {
        return new EmployeeResignedEvent(
                tenantId, organizationId, employeeId, resignedAt, reason, Instant.now());
    }
}
