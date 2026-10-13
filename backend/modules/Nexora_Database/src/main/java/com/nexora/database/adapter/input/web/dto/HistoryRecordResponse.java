package com.nexora.database.adapter.input.web.dto;

import com.nexora.database.domain.model.QueryHistoryEntry;
import java.time.Instant;

/**
 * 查询历史行响应（{@code 04} §3.7）。
 *
 * <p>⚠️ {@code sqlText} **完整返回**（产品选择 {@code 00} D9）；
 * {@code REJECTED} 行的 {@code violationRule} 必非空、计数列必空（库层双向 CHECK
 * 保证「读到的形状」与「写入的形状」一致）。
 *
 * @param id            历史行 id
 * @param connectionId  连接标识
 * @param connectionName 连接名快照（改名不改旧史）
 * @param userId        用户标识
 * @param username      账号名快照（改名不改旧史）
 * @param databaseName  库名快照（可空）
 * @param sqlText       SQL 原文
 * @param status        状态（SUCCEEDED / TRUNCATED / TIMEOUT / REJECTED / FAILED）
 * @param violationRule 被拒时命中的规则号（R1–R6；其余状态为空）
 * @param rowCount      行数（成功族；其余为空）
 * @param elapsedMillis 耗时（成功族 / 超时 / 失败；被拒为空）
 * @param createdAt     执行时间
 */
public record HistoryRecordResponse(
        Long id,
        long connectionId,
        String connectionName,
        long userId,
        String username,
        String databaseName,
        String sqlText,
        String status,
        String violationRule,
        Integer rowCount,
        Long elapsedMillis,
        Instant createdAt) {

    /**
     * 由领域条目装配。
     *
     * @param entry 历史条目
     * @return 响应
     */
    public static HistoryRecordResponse from(QueryHistoryEntry entry) {
        return new HistoryRecordResponse(
                entry.id(),
                entry.connectionId(),
                entry.connectionNameSnapshot(),
                entry.userId(),
                entry.usernameSnapshot(),
                entry.databaseNameSnapshot(),
                entry.sqlText().value(),
                entry.status().name(),
                entry.violationRule(),
                entry.rowCount(),
                entry.elapsedMillis(),
                entry.createdAt());
    }
}
