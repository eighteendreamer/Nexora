package com.nexora.organization.adapter.input.web.dto;

import com.nexora.organization.application.query.EmployeeDepartmentView;
import java.time.LocalDate;

/**
 * 员工所属部门响应。
 *
 * @param departmentId   部门标识
 * @param departmentCode 部门编码
 * @param departmentName 部门名称
 * @param primary        是否为主部门
 * @param joinedAt       加入该部门的日期，可为空
 */
public record EmployeeDepartmentResponse(
        Long departmentId,
        String departmentCode,
        String departmentName,
        boolean primary,
        LocalDate joinedAt) {

    /**
     * 由读模型转换。
     *
     * @param view 部门视图
     * @return 响应 DTO
     */
    public static EmployeeDepartmentResponse from(EmployeeDepartmentView view) {
        return new EmployeeDepartmentResponse(
                view.departmentId(),
                view.departmentCode(),
                view.departmentName(),
                view.primary(),
                view.joinedAt());
    }
}
