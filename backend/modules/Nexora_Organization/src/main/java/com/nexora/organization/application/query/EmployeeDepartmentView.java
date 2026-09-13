package com.nexora.organization.application.query;

import java.time.LocalDate;

/**
 * 员工所属部门视图。
 *
 * <p>对应 {@code 04-api-contract.md} §6.2：员工详情需返回所属部门列表
 * （含主部门标记）。部门名称一并带上，避免前端拿标识再查一次。
 *
 * @param departmentId   部门标识
 * @param departmentCode 部门编码
 * @param departmentName 部门名称
 * @param primary        是否为主部门
 * @param joinedAt       加入该部门的日期，可为 {@code null}
 */
public record EmployeeDepartmentView(
        Long departmentId,
        String departmentCode,
        String departmentName,
        boolean primary,
        LocalDate joinedAt) {
}
