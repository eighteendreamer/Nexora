package com.nexora.organization.adapter.input.web.dto;

import com.nexora.organization.domain.model.Employee;
import java.time.LocalDate;

/**
 * 员工响应（列表项）。
 *
 * @param id           员工标识
 * @param employeeNo   工号
 * @param name         姓名
 * @param email        邮箱，可为空
 * @param phone        手机号，可为空
 * @param positionId   岗位标识，可为空
 * @param status       员工状态
 * @param hiredAt      入职日期，可为空
 * @param resignedAt   离职日期，可为空
 * @param userId       关联账号标识，可为空
 * @param organizationId 所属企业标识
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record EmployeeResponse(
        Long id,
        String employeeNo,
        String name,
        String email,
        String phone,
        Long positionId,
        String status,
        LocalDate hiredAt,
        LocalDate resignedAt,
        String userId,
        Long organizationId,
        String employmentType,
        String workLocation,
        Long managerEmployeeId) {

    /**
     * 由领域对象转换。
     *
     * @param employee 员工聚合
     * @return 响应 DTO
     */
    public static EmployeeResponse from(Employee employee) {
        return new EmployeeResponse(
                employee.getId(),
                employee.getEmployeeNo().value(),
                employee.getName().value(),
                employee.getEmail() == null ? null : employee.getEmail().value(),
                employee.getPhone() == null ? null : employee.getPhone().value(),
                employee.getPositionId(),
                employee.getStatus().name(),
                employee.getHiredAt(),
                employee.getResignedAt(),
                employee.getUserId(),
                employee.getOrganizationId(),
                employee.getEmploymentType(),
                employee.getWorkLocation(),
                employee.getManagerEmployeeId());
    }
}
