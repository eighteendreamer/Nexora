package com.nexora.organization.adapter.input.web.dto;

import com.nexora.organization.application.query.EmployeeDetail;
import java.time.LocalDate;
import java.util.List;

/**
 * 员工详情响应。
 *
 * <p>对应 {@code 04-api-contract.md} §6.2：包含所属部门列表（含主部门标记）、
 * 团队列表与岗位信息。
 *
 * @param id                  员工标识
 * @param employeeNo          工号
 * @param name                姓名
 * @param email               邮箱，可为空
 * @param phone               手机号，可为空
 * @param status              员工状态
 * @param hiredAt             入职日期，可为空
 * @param resignedAt          离职日期，可为空
 * @param userId              关联账号标识，可为空
 * @param organizationId      所属企业标识
 * @param positionId          岗位标识，可为空
 * @param positionName        岗位名称，未设置岗位时为空
 * @param primaryDepartmentId 主部门标识，未设置时为空
 * @param departments         所属部门列表，主部门排在首位
 * @param teams               所属团队列表
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record EmployeeDetailResponse(
        Long id,
        String employeeNo,
        String name,
        String email,
        String phone,
        String status,
        LocalDate hiredAt,
        LocalDate resignedAt,
        String userId,
        Long organizationId,
        Long positionId,
        String positionName,
        Long primaryDepartmentId,
        List<EmployeeDepartmentResponse> departments,
        List<EmployeeTeamResponse> teams,
        String employmentType,
        String workLocation,
        Long managerEmployeeId) {

    public EmployeeDetailResponse {
        departments = departments == null ? List.of() : List.copyOf(departments);
        teams = teams == null ? List.of() : List.copyOf(teams);
    }

    /**
     * 由读模型转换。
     *
     * @param detail 员工详情读模型
     * @return 响应 DTO
     */
    public static EmployeeDetailResponse from(EmployeeDetail detail) {
        var employee = detail.employee();
        return new EmployeeDetailResponse(
                employee.getId(),
                employee.getEmployeeNo().value(),
                employee.getName().value(),
                employee.getEmail() == null ? null : employee.getEmail().value(),
                employee.getPhone() == null ? null : employee.getPhone().value(),
                employee.getStatus().name(),
                employee.getHiredAt(),
                employee.getResignedAt(),
                employee.getUserId(),
                employee.getOrganizationId(),
                employee.getPositionId(),
                detail.positionName(),
                detail.primaryDepartmentId(),
                detail.departments().stream().map(EmployeeDepartmentResponse::from).toList(),
                detail.teams().stream().map(EmployeeTeamResponse::from).toList(),
                employee.getEmploymentType(),
                employee.getWorkLocation(),
                employee.getManagerEmployeeId());
    }
}
