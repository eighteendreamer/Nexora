package com.nexora.organization.application.command;

import java.time.LocalDate;

/**
 * 员工入职命令。
 *
 * @param hiredAt 入职日期，可为 {@code null} 表示取当天
 */
public record OnboardEmployeeCommand(LocalDate hiredAt) {
}
