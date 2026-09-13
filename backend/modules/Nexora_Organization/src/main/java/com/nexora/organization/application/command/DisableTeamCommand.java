package com.nexora.organization.application.command;

/**
 * 停用团队命令。
 *
 * @param reason 停用原因，写入审计
 */
public record DisableTeamCommand(String reason) {
}
