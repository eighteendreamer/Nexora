package com.nexora.deployment.adapter.input.web.dto;

import com.nexora.deployment.application.command.CreateEnvironmentCommand;

/**
 * 新建环境请求体（{@code 04} §2.1 端点 2）。
 *
 * @param name            名称
 * @param protectionLevel 保护级别（`NORMAL` / `PROTECTED`；可空 → `NORMAL`）
 * @param description     描述（可空）
 * @param confirmed       二次确认（缺 → 428）
 */
public record SaveEnvironmentRequest(
        String name, String protectionLevel, String description, Boolean confirmed) {

    /**
     * 转命令。
     *
     * @return 命令
     */
    public CreateEnvironmentCommand toCommand() {
        return new CreateEnvironmentCommand(name, protectionLevel, description, confirmed);
    }
}
