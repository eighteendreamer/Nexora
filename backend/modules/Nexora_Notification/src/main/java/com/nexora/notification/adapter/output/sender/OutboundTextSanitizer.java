package com.nexora.notification.adapter.output.sender;

import java.util.regex.Pattern;

/**
 * 供应商响应文本的脱敏（{@code 02-domain-model} §四 第 5 条）。
 *
 * <h2>⚠️⚠️ 为什么必须有它</h2>
 * <p>供应商的响应体里<strong>可能回显我们发出去的内容</strong>（含收件人邮箱/手机号）——
 * 把它原样写进 {@code notification_delivery.outcome_message} 就等于
 * <strong>把 PII 复制了一份</strong>（而投递日志的保留期比通知长，且读它的人更多）。
 *
 * <p>⚠️ 值对象 {@link com.nexora.notification.domain.model.DeliveryOutcome} <strong>只</strong>
 * 管长度上限 —— 它<strong>不知道什么是敏感的</strong>（那是渠道知识，属于适配器）。
 * 这正是 {@code 02} §四 第 5 条写「脱敏是<strong>适配器</strong>的责任」的原因。
 *
 * <h2>⚠️ 它是纯函数，因此可以脱离网络穷举测试</h2>
 * <p>{@code MEMORY.md} 2.7 第 ③ 条。
 *
 * <h2>⚠️ 如实登记：它是「降低泄露面」而不是「保证不泄露」</h2>
 * <p>正则只能认<strong>常见形状</strong>的邮箱与长数字串。若要<strong>保证</strong>不泄露，
 * 唯一可靠的做法是<strong>完全不留响应体</strong> —— 本实现选择保留（有排障价值），
 * 因此对它的定位是「<strong>缓解</strong>」。
 */
final class OutboundTextSanitizer {

    /** 邮箱形状（保守：只认最典型的一种，避免误伤正常文本）。 */
    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    /** 连续 7 位以上的数字（手机号、订单号、长 id）。 */
    private static final Pattern LONG_DIGITS = Pattern.compile("\\d{7,}");

    private OutboundTextSanitizer() {
    }

    /**
     * 脱敏并归一化。
     *
     * @param raw 原始文本，可为 {@code null}
     * @return 脱敏后的文本（<strong>永不为 {@code null}</strong>）
     */
    static String sanitize(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        // ① 控制字符（含换行/制表）→ 空格：避免日志被注入换行（日志伪造）
        String cleaned = raw.replaceAll("[\\p{Cntrl}]", " ");
        // ② 邮箱 → ***@***
        cleaned = EMAIL.matcher(cleaned).replaceAll("***@***");
        // ③ 长数字串 → ***
        cleaned = LONG_DIGITS.matcher(cleaned).replaceAll("***");
        // ④ 折叠空白
        return cleaned.trim().replaceAll("\\s{2,}", " ");
    }
}
