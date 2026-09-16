package com.nexora.iam.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;

/**
 * 角色名称值对象。
 *
 * <p>对应 {@code 02-domain-model.md} §8：去空白后 1–32 字符。
 *
 * @param value 角色名称
 */
public record RoleName(String value) {

    private static final int MAX_LENGTH = 32;

    public RoleName {
        if (value == null || value.isBlank()) {
            throw new NexoraException(IamErrorCode.IAM_ROLE_NAME_INVALID, "角色名称不能为空");
        }
        String normalized = value.trim();
        if (normalized.length() > MAX_LENGTH) {
            throw new NexoraException(
                    IamErrorCode.IAM_ROLE_NAME_INVALID,
                    "角色名称长度不能超过 " + MAX_LENGTH + " 个字符，实际长度：" + normalized.length());
        }
        value = normalized;
    }

    /**
     * 构造角色名称。
     *
     * @param value 角色名称
     * @return 角色名称值对象
     */
    public static RoleName of(String value) {
        return new RoleName(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
