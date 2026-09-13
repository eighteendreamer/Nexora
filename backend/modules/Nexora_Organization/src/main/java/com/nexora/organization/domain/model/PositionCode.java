package com.nexora.organization.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import java.util.regex.Pattern;

/**
 * 岗位编码值对象。
 *
 * @param value 编码值，字母、数字、下划线、连字符，长度 1–32
 */
public record PositionCode(String value) {

    /** 编码格式：字母、数字、下划线、连字符，长度 1–32。 */
    private static final Pattern PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,32}$");

    public PositionCode {
        if (value == null || value.isBlank()) {
            throw new NexoraException(OrganizationErrorCode.POSITION_CODE_INVALID, "岗位编码不能为空");
        }
        String normalized = value.trim();
        if (!PATTERN.matcher(normalized).matches()) {
            throw new NexoraException(
                    OrganizationErrorCode.POSITION_CODE_INVALID,
                    "岗位编码需匹配 ^[A-Za-z0-9_-]{1,32}$，实际输入：" + normalized);
        }
        value = normalized;
    }

    /**
     * 构造岗位编码。
     *
     * @param value 编码值
     * @return 岗位编码
     */
    public static PositionCode of(String value) {
        return new PositionCode(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
