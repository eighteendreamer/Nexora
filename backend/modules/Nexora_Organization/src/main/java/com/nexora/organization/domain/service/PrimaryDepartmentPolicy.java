package com.nexora.organization.domain.service;

import com.nexora.organization.domain.model.EmployeeDepartment;
import com.nexora.organization.domain.repository.EmployeeDepartmentRepository;
import java.util.List;
import java.util.Objects;

/**
 * 主部门唯一性策略。
 *
 * <p>对应 {@code 02-domain-model.md} §7 不变式 2 与 §12：
 * 「一名员工最多有一个主部门」是<strong>跨记录</strong>约束，
 * 需要统计同一员工的其它关系记录，因此不能放在聚合内。
 *
 * <p>本策略与数据库的部分唯一索引
 * {@code uk_emp_dept_primary (tenant_id, employee_id) WHERE is_primary}
 * 形成<strong>双重保证</strong>（设计决策 D20）：并发设置主部门时业务层校验会失效，
 * 数据库约束不会。两者都在，是因为它们解决的不是同一个问题——
 * 前者给出可读错误，后者保证正确性。
 */
public class PrimaryDepartmentPolicy {

    private final EmployeeDepartmentRepository employeeDepartmentRepository;

    public PrimaryDepartmentPolicy(EmployeeDepartmentRepository employeeDepartmentRepository) {
        this.employeeDepartmentRepository = Objects.requireNonNull(
                employeeDepartmentRepository, "员工部门关系仓储不能为空");
    }

    /**
     * 清除该员工除保留部门外的其它主部门标记。
     *
     * @param tenantId         租户标识
     * @param organizationId   企业标识
     * @param employeeId       员工标识
     * @param keepDepartmentId 需要保留为主部门的部门标识
     * @param operatorId       操作人
     */
    public void clearOtherPrimary(
            long tenantId,
            long organizationId,
            long employeeId,
            long keepDepartmentId,
            String operatorId) {
        List<EmployeeDepartment> relations = employeeDepartmentRepository.findByEmployee(
                tenantId, organizationId, employeeId);
        for (EmployeeDepartment relation : relations) {
            if (relation.isPrimary() && relation.getDepartmentId() != keepDepartmentId) {
                relation.clearPrimary(operatorId);
                employeeDepartmentRepository.save(relation);
            }
        }
    }
}
