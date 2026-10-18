package com.nexora.deployment.application.command;

/**
 * 修改环境的命令（{@code 04} §2.1 端点 3）。
 *
 * <p>⚠️ <strong>`null` = 不改</strong>（{@code MEMORY.md} 2.14）——
 * 「只改描述」的请求不该顺手把保护级别改回 `NORMAL`（那是<strong>关掉审批</strong>）。
 *
 * @param name            新名称（`null` = 不改）
 * @param protectionLevel 新保护级别（`null` = 不改）
 * @param description     新描述（`null` = 不改；`""` = 清空）
 * @param version         期望版本（必填 —— 乐观锁）
 * @param confirmed       二次确认（缺 → 428）
 */
public record UpdateEnvironmentCommand(
        String name, String protectionLevel, String description, Long version, Boolean confirmed) {
}
