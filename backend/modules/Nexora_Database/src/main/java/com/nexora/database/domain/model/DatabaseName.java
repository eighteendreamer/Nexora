package com.nexora.database.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.domain.DatabaseErrorCode;

/**
 * 数据库名 / 目录名（{@code 02} §3.2 不变式 6）。
 *
 * <p>⚠️ <b>可空是聚合层的事</b>（连接可以不指定库）；本值对象只在「有值」时存在并校验。
 * PG：指定库名 = 连接的默认库（一个连接一个库）；MySQL：预选的目录
 * （执行 scope 的口径见 {@code 02} §6.1 / §九-1）。
 *
 * <p>禁 {@code "} 与空白：库名会进入 JDBC URL 的路径段与错误文案，
 * 这两个字符是「结构撑破」的边界（与 {@link HostName} 同一族判据）。
 *
 * @param value 库名
 */
public record DatabaseName(String value) {

    /** 最长 63（PostgreSQL 的标识符上限——两库取更严的一侧）。 */
    private static final int MAX_LENGTH = 63;

    /**
     * 构造并校验。
     *
     * @param value 库名
     * @throws NexoraException 为空 / 过长 / 含引号或空白
     */
    public DatabaseName {
        if (value == null || value.isBlank()) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID, "数据库名不能为空（不指定时请不要传该字段）");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID,
                    "数据库名不能超过 " + MAX_LENGTH + " 个字符");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch == '"' || Character.isWhitespace(ch) || ch < 0x20 || ch == 0x7F) {
                throw new NexoraException(
                        DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID,
                        "数据库名不得包含引号、空白或控制字符");
            }
        }
        value = trimmed;
    }

    @Override
    public String toString() {
        return value;
    }
}
