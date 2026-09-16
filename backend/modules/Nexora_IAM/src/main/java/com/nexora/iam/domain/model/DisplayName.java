package com.nexora.iam.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;

/**
 * 显示名值对象。
 *
 * <p>对应 {@code 02-domain-model.md} §8：去空白后 1–32 字符。
 *
 * @param value 显示名
 */
public record DisplayName(String value) {

    private static final int MAX_LENGTH = 32;

    public DisplayName {
        if (value == null || value.isBlank()) {
            throw new NexoraException(IamErrorCode.IAM_DISPLAY_NAME_INVALID, "显示名不能为空");
        }
        String normalized = value.trim();
        if (normalized.length() > MAX_LENGTH) {
            throw new NexoraException(
                    IamErrorCode.IAM_DISPLAY_NAME_INVALID,
                    "显示名长度不能超过 " + MAX_LENGTH + " 个字符，实际长度：" + normalized.length());
        }
        value = normalized;
    }

    /**
     * 构造显示名。
     *
     * @param value 显示名
     * @return 显示名值对象
     */
    public static DisplayName of(String value) {
        return new DisplayName(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
