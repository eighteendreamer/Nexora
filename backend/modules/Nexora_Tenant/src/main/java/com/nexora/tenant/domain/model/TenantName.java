package com.nexora.tenant.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.tenant.domain.TenantErrorCode;

/**
 * 租户名称值对象。
 *
 * @param value 名称，去首尾空白后 1–64 字符
 */
public record TenantName(String value) {

    private static final int MAX_LENGTH = 64;

    public TenantName {
        if (value == null || value.isBlank()) {
            throw new NexoraException(TenantErrorCode.TENANT_NAME_INVALID, "租户名称不能为空");
        }
        String normalized = value.trim();
        if (normalized.length() > MAX_LENGTH) {
            throw new NexoraException(
                    TenantErrorCode.TENANT_NAME_INVALID,
                    "租户名称长度不能超过 " + MAX_LENGTH + " 个字符，实际长度：" + normalized.length());
        }
        value = normalized;
    }

    /**
     * 构造租户名称。
     *
     * @param value 名称
     * @return 租户名称
     */
    public static TenantName of(String value) {
        return new TenantName(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
