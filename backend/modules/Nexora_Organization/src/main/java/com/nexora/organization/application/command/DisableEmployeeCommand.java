package com.nexora.organization.application.command;

/**
 * 禁用员工命令。
 *
 * @param reason 禁用原因，写入审计
 */
public record DisableEmployeeCommand(String reason) {
}
