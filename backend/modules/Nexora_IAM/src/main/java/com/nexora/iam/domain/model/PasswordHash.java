package com.nexora.iam.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;
import java.util.regex.Pattern;

/**
 * 密码散列值对象。
 *
 * <p>对应 {@code 02-domain-model.md} §2.5 与 §8：只存散列，<strong>永不存明文</strong>，
 * 且必须带算法标识前缀（如 {@code $2a$…}），便于将来平滑升级算法
 * （实施文档 §57：Secrets 禁止明文进入代码、日志、审计）。
 *
 * <p>本值对象刻意<strong>不</strong>覆盖 {@link #toString()}：
 * 默认实现只输出类型与身份哈希，散列不会随日志意外外泄。
 *
 * @param value BCrypt 散列串
 */
public record PasswordHash(String value) {

    private static final int MAX_LENGTH = 128;

    /** BCrypt 散列：{@code $2a$10$} 前缀 + 22 字符盐 + 31 字符摘要。 */
    private static final Pattern PATTERN = Pattern.compile("^\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}$");

    public PasswordHash {
        if (value == null || value.isBlank()) {
            throw new NexoraException(IamErrorCode.IAM_PASSWORD_HASH_INVALID, "密码散列不能为空");
        }
        String normalized = value.trim();
        if (normalized.length() > MAX_LENGTH) {
            throw new NexoraException(
                    IamErrorCode.IAM_PASSWORD_HASH_INVALID,
                    "密码散列长度不能超过 " + MAX_LENGTH + " 个字符，实际长度：" + normalized.length());
        }
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    IamErrorCode.IAM_PASSWORD_HASH_INVALID,
                    "密码散列必须带算法标识前缀（BCrypt，形如 $2a$10$…）");
        }
        value = normalized;
    }

    /**
     * 构造密码散列。
     *
     * @param value BCrypt 散列串
     * @return 密码散列值对象
     */
    public static PasswordHash of(String value) {
        return new PasswordHash(value);
    }
}
