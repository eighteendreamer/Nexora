package com.nexora.project.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 项目成员移除 / 离职回收事件。
 *
 * <p>预期订阅方：M20 通知。
 *
 * <p><strong>{@code reason} 字段是刻意的</strong>：同一事件、两种原因、审计待遇不同。
 *
 * <table border="1">
 *   <caption>两种原因</caption>
 *   <tr><th>取值</th><th>来源</th><th>审计差异</th></tr>
 *   <tr><td>{@code MANUAL}</td><td>人工移除</td>
 *       <td><strong>有审计</strong>（{@code project.member.remove}，高危，二次确认）</td></tr>
 *   <tr><td>{@code RESIGNED}</td><td>M02 离职事件触发的回收</td>
 *       <td><strong>无审计</strong>——起因已在 M02 的 {@code EmployeeResignedEvent} 审计里，
 *           M06 再记一条会产生「因果相同的两条记录」</td></tr>
 * </table>
 *
 * <p>审计回答「<strong>谁</strong>在什么时候做了什么」。人工移除有「谁」；
 * 离职回收的「谁」是那个离职的员工自己，而这件事已经由 M02 覆盖。
 *
 * <p><strong>注意本事件的 {@code reason} 与库表 {@code left_reason} 不是同一套取值</strong>：
 * 库表用 {@code RESIGNED} / {@code REMOVED} / {@code DISABLED} 记录存储事实，
 * 事件用 {@code MANUAL} / {@code RESIGNED} 表达通知语义。两者刻意不合并。
 *
 * @param tenantId   租户标识
 * @param projectId  项目标识
 * @param employeeId 员工标识
 * @param reason     移除原因（{@code MANUAL} / {@code RESIGNED}）
 * @param occurredAt 事件发生时间
 */
public record ProjectMemberRemovedEvent(
        long tenantId,
        long projectId,
        long employeeId,
        String reason,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 原因或发生时间为空
     */
    public ProjectMemberRemovedEvent {
        Objects.requireNonNull(reason, "移除原因不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
