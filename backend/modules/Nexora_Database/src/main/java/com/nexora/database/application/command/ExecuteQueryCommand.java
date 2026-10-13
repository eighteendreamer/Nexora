package com.nexora.database.application.command;

/**
 * 执行只读 SQL 的命令（{@code POST /database/query}，{@code 04} §3.6）。
 *
 * <p>⚠️ 命令里<strong>没有</strong>：JDBC URL / 驱动类名 / 凭据 / 任何「已校验」标记
 * （{@code 01} D101：前端只传 {@code connectionId + SQL}）——
 * 「已校验」若能从外部传入，检查器这条防线就被绕过了。
 *
 * <p>⚠️ 也<strong>没有</strong> {@code confirmed}（{@code 04} §2.4：对已确认配置的高频只读动作，
 * 治理在权限点 + 审计 + 限额，不在二次确认 —— M13 {@code collect} 先例）。
 *
 * @param connectionId 连接标识（必填）
 * @param sql          只读 SQL 原文（≤ 64 KB 字节；空白 → 400）
 */
public record ExecuteQueryCommand(Long connectionId, String sql) {
}
