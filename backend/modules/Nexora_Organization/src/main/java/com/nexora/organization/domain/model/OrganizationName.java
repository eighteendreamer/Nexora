package com.nexora.organization.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;

/**
 * 企业名称值对象。名称与简称共用本类型。
 *
 * @param value 名称，去首尾空白后 1–64 字符
 */
public record OrganizationName(String value) {

    private static final int MAX_LENGTH = 64;

    public OrganizationName {
        if (value == null || value.isBlank()) {
            throw new NexoraException(OrganizationErrorCode.ORGANIZATION_NAME_INVALID, "企业名称不能为空");
        }
        String normalized = value.trim();
        if (normalized.length() > MAX_LENGTH) {
            throw new NexoraException(
                    OrganizationErrorCode.ORGANIZATION_NAME_INVALID,
                    "企业名称长度不能超过 " + MAX_LENGTH + " 个字符，实际长度：" + normalized.length());
        }
        value = normalized;
    }

    /**
     * 构造企业名称。
     *
     * @param value 名称
     * @return 企业名称
     */
    public static OrganizationName of(String value) {
        return new OrganizationName(value);
    }

    /**
     * 构造可空的企业名称，用于简称这类非必填字段。
     *
     * @param value 名称，为 {@code null} 或空白时返回 {@code null}
     * @return 企业名称或 {@code null}
     */
    public static OrganizationName ofNullable(String value) {
        return (value == null || value.isBlank()) ? null : new OrganizationName(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
