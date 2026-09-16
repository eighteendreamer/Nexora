package com.nexora.iam.application.command;

/**
 * 禁用用户命令（高危，需二次确认）。
 *
 * @param reason    禁用原因
 * @param confirmed 是否已二次确认
 */
public record DisableUserCommand(String reason, boolean confirmed) {
}
