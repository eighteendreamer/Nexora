package com.nexora.database.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.domain.DatabaseErrorCode;
import java.nio.charset.StandardCharsets;

/**
 * SQL 原文（{@code 02} §3.2 与 {@code 03} §2.3 的 64 KB 口径）。
 *
 * <p>⚠️ <b>长度是字节口径（UTF-8），不是字符数</b> —— 与库层
 * {@code ck_database_query_history_sql_size（octet_length(sql_text) <= 65536）}
 * <u>同一把尺</u>（{@code 09} §九 第 6 条：两边口径不一致时，英文 SQL 能过、中文注释多的会
 * 「应用层放行、库层拒绝」——报错指向错误方向）。
 *
 * <p>⚠️ <b>空白 SQL 不在这里拦</b>：它由检查器的 R2 规则给出「SQL 为空」（400
 * {@code DATABASE_SQL_NOT_ALLOWED}）——空白的语义是「没有可执行的东西」，
 * 归检查器一处处理（避免两条路径报两种码）。
 *
 * @param value SQL 原文
 */
public record SqlText(String value) {

    /** 上限 64 KB（字节）。 */
    public static final int MAX_BYTES = 65_536;

    /**
     * 构造并校验。
     *
     * @param value SQL 原文
     * @throws NexoraException 为空引用（NPE 级）或超长（400）
     */
    public SqlText {
        if (value == null) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_SQL_NOT_ALLOWED, "SQL 不能为空");
        }
        int bytes = value.getBytes(StandardCharsets.UTF_8).length;
        if (bytes > MAX_BYTES) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_SQL_TOO_LARGE,
                    "SQL 过长（" + bytes + " 字节，上限 " + MAX_BYTES + " 字节）");
        }
    }

    /** 只读用途的便捷访问（历史落库与审计摘要都用它）。 */
    @Override
    public String toString() {
        return value;
    }
}
