package com.nexora.notification.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 通知已接收事件（{@code 06-event-contract.md} §3.1）。
 *
 * <p>触发时机：一条通知被接收、落库为 {@code PENDING} 的那一刻。
 *
 * <p>预期订阅方：<strong>无</strong>（本模块调用方当前为零，见 {@code 00-scope} §二）——
 * 留着供 M12 的「最近动态」。⚠️ 那张表是<strong>建议</strong>不是契约（{@code MEMORY.md} 4.1）。
 *
 * <h2>⚠️⚠️ 载荷里<u>没有</u> {@code title} / {@code body}</h2>
 * <p>正文可能含<strong>业务敏感内容</strong>（「任务 X 的负责人是张三」），
 * 而事件会被<strong>持久化</strong>（Modulith 的事件注册表），
 * 保留期可能比通知本身更长。订阅方要正文<strong>自己查</strong>（用 {@code notificationId}）。
 *
 * <p>⚠️ 这与 M09 的 {@code TestCaseAttachmentAddedEvent} 同一条纪律：
 * 「事件带文件名（元数据），但<strong>不带 {@code storageKey}（敏感值）</strong>」。
 *
 * <h2>⚠️ 字段一律用裸类型</h2>
 * <p>{@code String} / {@code long} / {@code Instant} —— <strong>不用值对象</strong>：
 * 值对象会让订阅方被迫依赖本模块的 {@code domain.model}
 * （{@code TemplateCode} 这类单值 record 经 Jackson 还会输出 {@code {"value":"…"}}，
 * 见 {@code MEMORY.md} 5.6）。
 *
 * @param tenantId        租户标识
 * @param notificationId  通知标识
 * @param recipientUserId 收件人<strong>账号</strong> id（不是邮箱/手机号，{@code 02} §2.2）
 * @param templateCode    模板码（裸字符串）
 * @param createdAt       接收时刻
 */
public record NotificationCreatedEvent(
        long tenantId,
        long notificationId,
        long recipientUserId,
        String templateCode,
        Instant createdAt) {

    /**
     * 紧凑构造器：只做非空断言（值对象的不变式不在这里重复 —— 那是聚合的职责）。
     *
     * @param tenantId        租户标识
     * @param notificationId  通知标识
     * @param recipientUserId 收件人账号 id
     * @param templateCode    模板码
     * @param createdAt       接收时刻
     */
    public NotificationCreatedEvent {
        Objects.requireNonNull(templateCode, "模板码不可为空");
        Objects.requireNonNull(createdAt, "接收时刻不可为空");
    }

    /**
     * 构造事件。
     *
     * @param tenantId        租户标识
     * @param notificationId  通知标识
     * @param recipientUserId 收件人账号 id
     * @param templateCode    模板码
     * @param createdAt       接收时刻
     * @return 事件
     */
    public static NotificationCreatedEvent of(
            long tenantId, long notificationId, long recipientUserId, String templateCode,
            Instant createdAt) {
        return new NotificationCreatedEvent(
                tenantId, notificationId, recipientUserId, templateCode, createdAt);
    }
}
