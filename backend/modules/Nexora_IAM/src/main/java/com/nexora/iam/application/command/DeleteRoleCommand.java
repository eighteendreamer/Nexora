package com.nexora.iam.application.command;

/**
 * 删除角色命令（高危，需二次确认）。
 *
 * @param confirmed 是否已二次确认
 */
public record DeleteRoleCommand(boolean confirmed) {
}
