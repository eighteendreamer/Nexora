package com.nexora.database.adapter.input.web.dto;

import com.nexora.database.application.command.ExecuteQueryCommand;

/**
 * 执行只读 SQL 的请求体（{@code 04} §3.6）。
 *
 * <p>⚠️ 只有两个字段（{@code 01} D101）：{@code connectionId} + {@code sql}。
 * <strong>没有</strong> {@code confirmed}（免确认端点）、<strong>没有</strong>「已校验」标记
 * （若外部能传「已校验」，检查器这条防线就被绕过）。
 *
 * @param connectionId 连接标识
 * @param sql          只读 SQL 原文
 */
public record ExecuteQueryRequest(Long connectionId, String sql) {

    /**
     * 转命令。
     *
     * @return 命令
     */
    public ExecuteQueryCommand toCommand() {
        return new ExecuteQueryCommand(connectionId, sql);
    }
}
