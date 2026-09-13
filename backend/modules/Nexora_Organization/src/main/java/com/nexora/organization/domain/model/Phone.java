package com.nexora.organization.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import java.util.regex.Pattern;

/**
 * 手机号值对象，可为空。
 *
 * <p>对应 {@code 02-domain-model.md} §9：接受中国大陆手机号（可带 {@code +86} 前缀），
 * 也接受带国际区号的号码。空白输入归一化为 {@code null}。
 *
 * @param value 手机号，最长 32 字符
 */
public record Phone(String value) {

    private static final int MAX_LENGTH = 32;

    /** 中国大陆手机号（可带 +86 / 86 前缀）或国际格式 +区号号码。 */
    private static final Pattern PATTERN =
            Pattern.compile("^(?:\\+?86)?1[3-9]\\d{9}$|^\\+[1-9]\\d{5,19}$");

    public Phone {
        if (value == null || value.isBlank()) {
            throw new NexoraException(OrganizationErrorCode.PHONE_INVALID, "手机号不能为空");
        }
        String normalized = value.trim();
        if (normalized.length() > MAX_LENGTH) {
            throw new NexoraException(
                    OrganizationErrorCode.PHONE_INVALID,
                    "手机号长度不能超过 " + MAX_LENGTH + " 个字符，实际长度：" + normalized.length());
        }
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    OrganizationErrorCode.PHONE_INVALID, "手机号格式不合法，实际输入：" + normalized);
        }
        value = normalized;
    }

    /**
     * 构造手机号。
     *
     * @param value 手机号
     * @return 手机号
     */
    public static Phone of(String value) {
        return new Phone(value);
    }

    /**
     * 构造可空手机号。
     *
     * @param value 手机号，为 {@code null} 或空白时返回 {@code null}
     * @return 手机号或 {@code null}
     */
    public static Phone ofNullable(String value) {
        return (value == null || value.isBlank()) ? null : new Phone(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
