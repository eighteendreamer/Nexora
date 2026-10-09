package com.nexora.notification.domain.model;

/**
 * 一次投递的结果（{@code 02-domain-model.md} §四 第 5 条）。
 *
 * <p>库层同源：{@code notification_delivery.outcome_code varchar(64)} 与
 * {@code outcome_message varchar(512)}。
 *
 * <h2>⚠️⚠️ {@code message} 必须是<u>已脱敏</u>的</h2>
 * <p>供应商的响应体里<strong>可能回显我们发出去的内容</strong>
 * （含收件人地址、正文片段）—— 原样存进投递日志就等于
 * <strong>把 PII 复制了一份</strong>，而投递日志的保留期比通知本身更长
 * （{@code 02} §四 第 5 条）。
 *
 * <p>⚠️ <strong>脱敏是调用方（发送适配器）的责任，不是本值对象的</strong> ——
 * 本类<strong>不知道</strong>什么算敏感（它没有收件人、没有正文）。
 * 让值对象去猜会让「脱敏规则」变成一份<strong>猜出来的</strong>实现。
 *
 * <blockquote>
 * ⚠️ <strong>判据：值对象只能做「看自己就能判断」的事。</strong>
 * 需要外部信息的（脱敏、IP 校验、权限）一律下沉到有那些信息的那一层。
 * </blockquote>
 *
 * <p>⚠️ 本类<strong>只做长度上限</strong>，且<strong>截断而不抛错</strong> ——
 * 它是个<strong>诊断字段</strong>：因为「供应商的报错太长」而让整次投递失败，
 * 是把<strong>观测问题</strong>升级成<strong>业务问题</strong>。
 *
 * @param code    供应商的响应码（如 {@code 550} / {@code 429}）；可为 {@code null}
 * @param message 已脱敏的结果说明；可为 {@code null}，超长时<strong>截断</strong>
 */
public record DeliveryOutcome(String code, String message) {

    /** 响应码最大长度，与库层 {@code varchar(64)} 一致。 */
    public static final int CODE_MAX_LENGTH = 64;

    /** 说明最大长度，与库层 {@code varchar(512)} 一致。 */
    public static final int MESSAGE_MAX_LENGTH = 512;

    /**
     * 构造并规范化。
     *
     * @param code    响应码，可为 {@code null}
     * @param message 已脱敏的说明，可为 {@code null}
     */
    public DeliveryOutcome {
        code = normalize(code, CODE_MAX_LENGTH);
        message = normalize(message, MESSAGE_MAX_LENGTH);
    }

    /**
     * 构造一个结果。
     *
     * @param code    响应码，可为 {@code null}
     * @param message 已脱敏的说明，可为 {@code null}
     * @return 结果
     */
    public static DeliveryOutcome of(String code, String message) {
        return new DeliveryOutcome(code, message);
    }

    /**
     * 构造一个「无结果」的占位（例如 {@code PENDING} 时还没有结果）。
     *
     * @return 两个分量都为 {@code null} 的结果
     */
    public static DeliveryOutcome none() {
        return new DeliveryOutcome(null, null);
    }

    /**
     * 是否两个分量都为空。
     *
     * @return 都为空时返回 {@code true}
     */
    public boolean isEmpty() {
        return code == null && message == null;
    }

    /**
     * 归一化一个可空字符串：去首尾空白 → 空串转 {@code null} → 超长截断。
     *
     * @param raw       原值，可为 {@code null}
     * @param maxLength 上限
     * @return 归一化后的值，或 {@code null}
     */
    private static String normalize(String raw, int maxLength) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            // ⚠️ 空串与「没值」在这里是同一件事 —— 统一成 null，
            //    否则「有没有结果」会有两种表示
            return null;
        }
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }
}
