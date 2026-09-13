package com.nexora.organization.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import java.util.regex.Pattern;

/**
 * 企业编码值对象。
 *
 * <p>对应 {@code 02-domain-model.md} §9。编码是企业的业务主键：租户内唯一、
 * 创建后不可变。构造时即校验，非法值无法被构造出来。
 *
 * @param value 编码值
 */
public record OrganizationCode(String value) {

    /** 编码格式：小写字母开头，允许小写字母、数字、连字符，总长 2–32。 */
    private static final Pattern PATTERN = Pattern.compile("^[a-z][a-z0-9-]{1,31}$");

    public OrganizationCode {
        if (value == null || value.isBlank()) {
            throw new NexoraException(OrganizationErrorCode.ORGANIZATION_CODE_INVALID, "企业编码不能为空");
        }
        String normalized = value.trim();
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    OrganizationErrorCode.ORGANIZATION_CODE_INVALID,
                    "企业编码需匹配 ^[a-z][a-z0-9-]{1,31}$，实际输入：" + normalized);
        }
        value = normalized;
    }

    /**
     * 构造企业编码。
     *
     * @param value 编码值
     * @return 企业编码
     */
    public static OrganizationCode of(String value) {
        return new OrganizationCode(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
