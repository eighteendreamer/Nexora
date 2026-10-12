package com.nexora.database.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 连接名称（{@code 02} §3.2 不变式 1）。
 *
 * <p>库层同源：{@code uk_database_connection_name}（租户内唯一、**软删后释放**——部分索引）。
 *
 * <p>校验口径照平台既有名称值对象（{@code ServerCredential}/{@code LogSource} 同款）：
 * 非空、≤ 64、不得含控制字符；<strong>不强制 ASCII 字符集</strong>（中文名是正常用法）。
 * 形状错误用平台码 {@link ErrorCode#BAD_REQUEST}（与 M13 的名称校验同款取舍——
 * 它不属于 16 个模块错误码的任何一个方向）。
 *
 * @param value 名称
 */
public record ConnectionName(String value) {

    /** 最长 64 字符（与库层 varchar(64) 同宽）。 */
    private static final int MAX_LENGTH = 64;

    /**
     * 构造并校验。
     *
     * @param value 名称
     * @throws NexoraException 为空 / 过长 / 含控制字符（400）
     */
    public ConnectionName {
        if (value == null || value.isBlank()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "连接名称不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "连接名称不能超过 " + MAX_LENGTH + " 个字符，实际：" + trimmed.length());
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch < 0x20 || ch == 0x7F) {
                throw new NexoraException(ErrorCode.BAD_REQUEST, "连接名称不得包含控制字符");
            }
        }
        value = trimmed;
    }

    @Override
    public String toString() {
        return value;
    }
}
