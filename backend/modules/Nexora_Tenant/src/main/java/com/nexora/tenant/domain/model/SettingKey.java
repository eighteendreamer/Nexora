package com.nexora.tenant.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.tenant.domain.TenantErrorCode;
import java.util.regex.Pattern;

/**
 * 配置键值对象。
 *
 * <p>强制点分命名空间（至少一段），避免出现 {@code timeout} 这种含义不明的键。
 * 示例：{@code tenant.profile.timezone}。
 *
 * @param value 配置键
 */
public record SettingKey(String value) {

    private static final Pattern PATTERN = Pattern.compile("^[a-z][a-z0-9]*(\\.[a-z][a-z0-9]*)+$");

    public SettingKey {
        if (value == null || value.isBlank()) {
            throw new NexoraException(TenantErrorCode.SETTING_KEY_INVALID, "配置键不能为空");
        }
        String normalized = value.trim();
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    TenantErrorCode.SETTING_KEY_INVALID,
                    "配置键需为点分命名空间（如 tenant.profile.timezone），实际输入：" + normalized);
        }
        value = normalized;
    }

    /**
     * 构造配置键。
     *
     * @param value 配置键
     * @return 配置键
     */
    public static SettingKey of(String value) {
        return new SettingKey(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
