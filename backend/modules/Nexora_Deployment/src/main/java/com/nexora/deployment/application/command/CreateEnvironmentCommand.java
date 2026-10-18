package com.nexora.deployment.application.command;

/**
 * 新建环境的命令（{@code 04} §2.1 端点 2）。
 *
 * @param name            名称
 * @param protectionLevel 保护级别（可空 → `NORMAL`）
 * @param description     描述（可空）
 * @param confirmed       二次确认（缺 → 428）
 */
public record CreateEnvironmentCommand(
        String name, String protectionLevel, String description, Boolean confirmed) {
}
