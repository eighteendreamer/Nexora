package com.nexora.deployment.adapter.input.web.dto;

import com.nexora.deployment.application.command.UpdateEnvironmentCommand;

/**
 * 修改环境请求体（{@code 04} §2.1 端点 3）。
 *
 * <p>⚠️ <strong>`null` = 不改</strong>（{@code MEMORY.md} 2.14）——「只改描述」的请求
 * 不该顺手把保护级别改回 `NORMAL`（那是<strong>关掉审批</strong>）。
 *
 * @param name            新名称（可空 = 不改）
 * @param protectionLevel 新保护级别（可空 = 不改）
 * @param description     新描述（可空 = 不改；`""` = 清空）
 * @param version         期望版本（必填）
 * @param confirmed       二次确认
 */
public record UpdateEnvironmentRequest(
        String name, String protectionLevel, String description, Long version, Boolean confirmed) {

    /**
     * 转命令。
     *
     * @return 命令
     */
    public UpdateEnvironmentCommand toCommand() {
        return new UpdateEnvironmentCommand(name, protectionLevel, description, version, confirmed);
    }
}
