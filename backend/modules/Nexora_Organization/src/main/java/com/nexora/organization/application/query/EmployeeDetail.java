package com.nexora.organization.application.query;

import com.nexora.organization.domain.model.Employee;
import java.time.LocalDate;
import java.util.List;

/**
 * 员工详情读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §6.2：员工详情包含所属部门列表（含主部门标记）、
 * 团队列表与岗位信息。岗位名称在读取时解析为字符串，前端无需再查岗位接口。
 *
 * @param employee       员工聚合
 * @param departments    所属部门视图列表，主部门排在首位
 * @param teams          所属团队视图列表
 * @param positionName   岗位名称，未设置岗位时为 {@code null}
 * @param primaryDepartmentId 主部门标识，未设置时为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record EmployeeDetail(
        Employee employee,
        List<EmployeeDepartmentView> departments,
        List<EmployeeTeamView> teams,
        String positionName,
        Long primaryDepartmentId) {

    public EmployeeDetail {
        departments = departments == null ? List.of() : List.copyOf(departments);
        teams = teams == null ? List.of() : List.copyOf(teams);
    }

    /**
     * 员工工号，便于日志与错误信息使用。
     *
     * @return 工号
     */
    public String employeeNo() {
        return employee.getEmployeeNo().value();
    }

    /**
     * 员工姓名。
     *
     * @return 姓名
     */
    public String name() {
        return employee.getName().value();
    }

    /**
     * 员工状态名。
     *
     * @return 状态名
     */
    public String status() {
        return employee.getStatus().name();
    }

    /**
     * 入职日期。
     *
     * @return 入职日期，可为 {@code null}
     */
    public LocalDate hiredAt() {
        return employee.getHiredAt();
    }
}
