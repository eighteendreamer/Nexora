package com.nexora.organization.application.command;

/**
 * 停用岗位命令。
 *
 * @param reason 停用原因，写入审计
 */
public record DisablePositionCommand(String reason) {
}
