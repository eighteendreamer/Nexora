package com.nexora.notification.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.domain.NotificationErrorCode;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 偏好的分类（{@code 02-domain-model.md} §五 的 {@code ChannelPreferencePolicy} 用到）。
 *
 * <p>形状：<strong>单段</strong> {@code [a-z][a-z0-9-]*} —— 例如 {@code task}、
 * {@code requirement}、{@code system}。它是 {@link TemplateCode} 的<strong>第一段</strong>。
 *
 * <p>库层同源：{@code ck_notification_preference_category_format}（{@code V2000}）。
 *
 * <h2>⚠️ 格式规则<u>只有一份实现</u></h2>
 * <p>正则复用 {@link TemplateCode#SEGMENT} —— 分类是模板码的首段，
 * 两者必须是<strong>同一条规则</strong>；各写一份会在某天不一致，
 * 而那时表现为「模板建得出来、偏好存不进去」（{@code MEMORY.md} 1.12）。
 *
 * @param value 分类
 */
public record PreferenceCategory(String value) {

    private static final Pattern PATTERN = Pattern.compile("^" + TemplateCode.SEGMENT + "$");

    /** 最大长度，与库层 {@code varchar(32)} 一致。 */
    public static final int MAX_LENGTH = 32;

    /**
     * 构造并校验。
     *
     * @param value 分类
     * @throws NexoraException 为空、超长或形状非法
     */
    public PreferenceCategory {
        Objects.requireNonNull(value, "分类不可为空");
        if (value.isBlank()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CATEGORY_INVALID, "分类不可为空白");
        }
        if (value.length() > MAX_LENGTH) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CATEGORY_INVALID,
                    "分类不能超过 " + MAX_LENGTH + " 个字符，实际：" + value.length());
        }
        if (!PATTERN.matcher(value).matches()) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CATEGORY_INVALID,
                    "分类必须是小写字母开头、只含小写字母/数字/连字符，实际：" + value);
        }
    }

    /**
     * 从可空值构造。
     *
     * @param value 分类，可为 {@code null}
     * @return 值对象，或 {@code null}
     */
    public static PreferenceCategory orNull(String value) {
        return value == null ? null : new PreferenceCategory(value);
    }
}
