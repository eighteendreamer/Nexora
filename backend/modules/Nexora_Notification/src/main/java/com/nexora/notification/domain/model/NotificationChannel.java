package com.nexora.notification.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.domain.NotificationErrorCode;

/**
 * 通知渠道（{@code 02-domain-model.md} §四 第 1 条）。
 *
 * <p>⚠️ <strong>四个取值与 §30 的四个渠道逐条对应</strong> ——
 * 库层 {@code ck_..._channel} 用的是同一份清单（{@code V2000}）。
 *
 * <p>⚠️ 枚举名直接落库（{@code varchar(16)}），因此<strong>重命名枚举会破坏已有数据</strong>。
 * 最长的是 {@code WEBHOOK}（7 字符），在 16 之内。
 */
public enum NotificationChannel {

    /** 邮件（走 {@code EmailProvider}，需要 {@code credentialRef}）。 */
    EMAIL,

    /** 短信（走 {@code SmsProvider}，需要 {@code credentialRef}）。 */
    SMS,

    /**
     * 站内信（收件箱）。
     *
     * <p>⚠️ <strong>它不经过任何 Provider</strong> —— 只写本模块自己的库，
     * 因此 {@code notification_provider} 里<strong>不该有</strong> {@code IN_APP} 的行，
     * 它的 {@code credentialRef} 恒为 {@code null}。
     */
    IN_APP,

    /** Webhook 出站（⚠️ <strong>本模块最重的安全面</strong>，见 {@code 01} D105）。 */
    WEBHOOK;

    /**
     * 该渠道是否需要外部 Provider（即是否需要 {@code credentialRef}）。
     *
     * <p>⚠️ 只有 {@link #IN_APP} 返回 {@code false} —— 它读写的都是本模块自己的库。
     *
     * @return 需要外部投递服务时为 {@code true}
     */
    public boolean requiresProvider() {
        return this != IN_APP;
    }

    /**
     * 解析渠道名。
     *
     * <p>⚠️ 与 M07/M08/M09 的 {@code parseStatus} 同形：<strong>先 trim + 大写，
     * 再精确匹配</strong>，不用 {@code valueOf} 直接吃用户输入（它区分大小写且异常消息不友好）。
     *
     * @param raw 渠道名
     * @return 渠道
     * @throws NexoraException 为空、空白或不在四个之内
     */
    public static NotificationChannel parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CHANNEL_UNSUPPORTED, "通知渠道不可为空");
        }
        String normalized = raw.trim().toUpperCase(java.util.Locale.ROOT);
        for (NotificationChannel channel : values()) {
            if (channel.name().equals(normalized)) {
                return channel;
            }
        }
        throw new NexoraException(
                NotificationErrorCode.NOTIFICATION_CHANNEL_UNSUPPORTED, "不支持的通知渠道：" + raw);
    }
}
