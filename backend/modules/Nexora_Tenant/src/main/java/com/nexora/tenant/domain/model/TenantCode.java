package com.nexora.tenant.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.tenant.domain.TenantErrorCode;
import java.util.regex.Pattern;

/**
 * 租户编码值对象。
 *
 * <p>对应 {@code 02-domain-model.md} §6。编码是租户的<strong>业务主键</strong>：
 * 全局唯一、创建后不可变。构造时即完成校验，非法值无法被构造出来，
 * 因此业务代码里不会出现「以为已经校验过」的假设。
 *
 * @param value 编码值
 */
public record TenantCode(String value) {

    /** 编码格式：小写字母开头，允许小写字母、数字、连字符，长度 3–32。 */
    private static final Pattern PATTERN = Pattern.compile("^[a-z][a-z0-9-]{2,31}$");

    public TenantCode {
        if (value == null || value.isBlank()) {
            throw new NexoraException(TenantErrorCode.TENANT_CODE_INVALID, "租户编码不能为空");
        }
        String normalized = value.trim();
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    TenantErrorCode.TENANT_CODE_INVALID,
                    "租户编码需匹配 ^[a-z][a-z0-9-]{2,31}$，实际输入：" + normalized);
        }
        value = normalized;
    }

    /**
     * 构造租户编码。
     *
     * @param value 编码值
     * @return 租户编码
     */
    public static TenantCode of(String value) {
        return new TenantCode(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
