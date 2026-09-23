package com.nexora.task.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 任务评论添加事件。
 *
 * <p><strong>不带评论正文</strong>（{@code 06-event-contract.md} §3.4 禁令 1）：
 * 正文最长 4000 字符，会让事件变重；且评论可能含个人评价。
 * 订阅方需要正文时应当<strong>回查</strong>——那会经过可见性校验，
 * 比事件直接带正文更安全。
 *
 * <p><strong>为什么不带 {@code parentCommentId}</strong>：
 * 订阅方的兴趣点是「这个任务多了一条评论」（M19 通知负责人），
 * 不是「它是回复还是顶层」——需要这个信息的订阅方回查详情即可。
 * 载荷保持最小是刻意的（{@code 06-event-contract.md} §3.4 的四条禁令）。
 *
 * <p>{@code authorEmployeeId} 可空：评论者可能没有员工档案
 * （例如平台管理员代建），而通知需要的是<strong>员工标识</strong>。
 *
 * @param tenantId         租户标识（异步线程里 {@code TenantContext} 可能为空，订阅方用它）
 * @param taskId           任务标识
 * @param projectId        所属项目标识
 * @param commentId        评论标识
 * @param authorEmployeeId 评论者的员工标识，可为 {@code null}
 * @param occurredAt       事件发生时间
 */
public record TaskCommentAddedEvent(
        long tenantId,
        long taskId,
        long projectId,
        long commentId,
        Long authorEmployeeId,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 发生时间为空
     */
    public TaskCommentAddedEvent {
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
