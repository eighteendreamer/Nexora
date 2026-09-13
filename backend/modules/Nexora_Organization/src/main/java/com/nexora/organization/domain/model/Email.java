package com.nexora.organization.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import java.util.regex.Pattern;

/**
 * 邮箱值对象，可为空。
 *
 * <p>员工档案允许先录入后补联系方式，因此提供 {@link #ofNullable(String)}：
 * 空白输入归一化为 {@code null}，而不是抛错。
 *
 * @param value 邮箱地址，最长 128 字符
 */
public record Email(String value) {

    private static final int MAX_LENGTH = 128;

    /** 邮箱格式：本地部分@域名，域名至少含一个点且顶级域不少于 2 个字母。 */
    private static final Pattern PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}$");

    public Email {
        if (value == null || value.isBlank()) {
            throw new NexoraException(OrganizationErrorCode.EMAIL_INVALID, "邮箱不能为空");
        }
        String normalized = value.trim();
        if (normalized.length() > MAX_LENGTH) {
            throw new NexoraException(
                    OrganizationErrorCode.EMAIL_INVALID,
                    "邮箱长度不能超过 " + MAX_LENGTH + " 个字符，实际长度：" + normalized.length());
        }
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    OrganizationErrorCode.EMAIL_INVALID, "邮箱格式不合法，实际输入：" + normalized);
        }
        value = normalized;
    }

    /**
     * 构造邮箱。
     *
     * @param value 邮箱地址
     * @return 邮箱
     */
    public static Email of(String value) {
        return new Email(value);
    }

    /**
     * 构造可空邮箱。
     *
     * @param value 邮箱地址，为 {@code null} 或空白时返回 {@code null}
     * @return 邮箱或 {@code null}
     */
    public static Email ofNullable(String value) {
        return (value == null || value.isBlank()) ? null : new Email(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
