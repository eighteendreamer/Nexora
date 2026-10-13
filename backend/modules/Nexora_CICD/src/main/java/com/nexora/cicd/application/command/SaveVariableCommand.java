package com.nexora.cicd.application.command;

/**
 * 变量写入的命令（{@code 04} §2.5 端点 19 —— **upsert 语义**：同键同作用域存在则更新值）。
 *
 * <p>⚠️ 变量是**明文**（可回显）——不要求 {@code confirmed}（{@code 04} §一 的
 * 「变量刻意不确认」）。
 *
 * @param key        键名（形状 ^[A-Z][A-Z0-9_]{0,63}$）
 * @param pipelineId 作用域（{@code null} = 租户级；创建后不可改）
 * @param value      值（明文；拒换行/NUL、≤4KB）
 */
public record SaveVariableCommand(String key, Long pipelineId, String value) {
}
