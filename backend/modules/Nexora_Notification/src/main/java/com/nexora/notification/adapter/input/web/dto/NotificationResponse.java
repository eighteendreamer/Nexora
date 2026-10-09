package com.nexora.notification.adapter.input.web.dto;

import com.nexora.notification.domain.model.Notification;
import java.time.Instant;

/**
 * 通知视图（{@code 04-api-contract} §3.1）。
 *
 * <p>⚠️ <strong>{@code body} 是渲染后的快照</strong>（{@code 02} §2.3）——
 * 用户看到的<strong>就是当时发出去的字</strong>。
 *
 * <p>⚠️ <strong>不含 {@code recipientUserId}</strong>：收件箱里的每一条都是「自己的」，
 * 回显它没有信息量；而多一个字段就多一个可能被误用的位置。
 *
 * @param id              通知标识
 * @param title           渲染后的标题快照
 * @param body            渲染后的正文快照
 * @param templateCode    模板码
 * @param status          汇总状态
 * @param suppressedCount ⚠️ 被偏好拦掉的渠道数（让界面能说清「你关掉了邮件」）
 * @param readAt          已读时刻，未读为 {@code null}
 * @param createdAt       接收时刻
 */
public record NotificationResponse(
        long id,
        String title,
        String body,
        String templateCode,
        String status,
        int suppressedCount,
        Instant readAt,
        Instant createdAt) {

    /**
     * 由聚合构造。
     *
     * @param notification 通知
     * @return 视图
     */
    public static NotificationResponse from(Notification notification) {
        return new NotificationResponse(
                notification.id(),
                notification.title(),
                notification.body(),
                notification.templateCode().value(),
                notification.status().name(),
                notification.suppressedCount(),
                notification.readAt(),
                notification.createdAt());
    }
}
