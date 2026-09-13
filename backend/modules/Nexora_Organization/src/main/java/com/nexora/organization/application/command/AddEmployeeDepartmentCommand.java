package com.nexora.organization.application.command;

import java.time.LocalDate;

/**
 * 添加员工部门归属命令。
 *
 * @param departmentId 部门标识
 * @param isPrimary    是否同时设为主部门
 * @param joinedAt     加入该部门的日期，可为 {@code null}
 */
public record AddEmployeeDepartmentCommand(
        Long departmentId, boolean isPrimary, LocalDate joinedAt) {
}
