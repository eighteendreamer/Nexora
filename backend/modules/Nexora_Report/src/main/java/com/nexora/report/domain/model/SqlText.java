package com.nexora.report.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.report.domain.ReportErrorCode;

/**
 * 只读 SQL 文本（**不解析**，只校验形状）。
 *
 * <h2>⚠️ 本模块<b>不解析 SQL</b></h2>
 * <p>只读闸门（多语句 / DML / DDL）在 M17 的执行链里（{@code 01} §十一）——
 * 同一规则只能有一处实现。这里只挡「空 / 超长 / 含 NUL」这类**形状**问题。
 *
 * @param value SQL 文本（已 trim）
 */
public record SqlText(String value) {

    /** 上限（20000 字符 —— 与库层 `char_length` 约束同值）。 */
    public static final int MAX_LENGTH = 20_000;

    /**
     * 构造（校验形状）。
     *
     * @param value 原始值
     */
    public SqlText {
        if (value == null || value.isBlank()) {
            throw new NexoraException(ReportErrorCode.REPORT_SQL_INVALID, "SQL 不能为空");
        }
        value = value.trim();
        if (value.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_SQL_INVALID,
                    "SQL 不能超过 " + MAX_LENGTH + " 个字符，实际：" + value.length());
        }
        if (value.indexOf('\0') >= 0) {
            throw new NexoraException(ReportErrorCode.REPORT_SQL_INVALID, "SQL 不得包含 NUL 字符");
        }
    }
}
