package com.nexora.tenant.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.tenant.domain.TenantErrorCode;
import java.util.regex.Pattern;

/**
 * 功能开关标识值对象。
 *
 * @param value 开关标识，如 {@code server-terminal}
 */
public record FeatureKey(String value) {

    private static final Pattern PATTERN = Pattern.compile("^[a-z][a-z0-9-]*$");

    public FeatureKey {
        if (value == null || value.isBlank()) {
            throw new NexoraException(TenantErrorCode.FEATURE_KEY_INVALID, "功能开关标识不能为空");
        }
        String normalized = value.trim();
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    TenantErrorCode.FEATURE_KEY_INVALID,
                    "功能开关标识需匹配 ^[a-z][a-z0-9-]*$，实际输入：" + normalized);
        }
        value = normalized;
    }

    /**
     * 构造功能开关标识。
     *
     * @param value 标识
     * @return 功能开关标识
     */
    public static FeatureKey of(String value) {
        return new FeatureKey(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
