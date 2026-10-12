package com.nexora.database.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.domain.DatabaseErrorCode;

/**
 * 凭据账号名（{@code 02} §4.2 不变式 1）—— **明文列**（它不是秘密：
 * 界面与审计都要显示「用哪个账号连的」；密码才走密文列）。
 *
 * <p>禁 {@code "} 与空白/控制字符（账号名会进入错误文案与日志——虽然它不敏感，
 * 但形状失控会污染这两处）。
 *
 * @param value 账号名
 */
public record CredentialUsername(String value) {

    /** 最长 128（与库层 varchar(128) 同宽）。 */
    private static final int MAX_LENGTH = 128;

    /**
     * 构造并校验。
     *
     * @param value 账号名
     * @throws NexoraException 为空 / 过长 / 含引号或空白（400，**不回显值**）
     */
    public CredentialUsername {
        if (value == null || value.isBlank()) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CREDENTIAL_INVALID, "数据库账号不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CREDENTIAL_INVALID,
                    "数据库账号不能超过 " + MAX_LENGTH + " 个字符");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch == '"' || Character.isWhitespace(ch) || ch < 0x20 || ch == 0x7F) {
                throw new NexoraException(
                        DatabaseErrorCode.DATABASE_CREDENTIAL_INVALID, "数据库账号不得包含引号、空白或控制字符");
            }
        }
        value = trimmed;
    }

    @Override
    public String toString() {
        return value;
    }
}
