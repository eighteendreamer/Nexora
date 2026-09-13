package com.nexora.organization.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.model.Employee;
import com.nexora.organization.domain.model.EmployeeStatus;
import java.util.Objects;

/**
 * 员工状态守卫。
 *
 * <p>对应 {@code 02-domain-model.md} §12 与 §6.4「离职后的约束」。
 * 归属关系（员工-部门、员工-团队）是独立聚合，它们无法自行得知员工状态，
 * 因此这条跨聚合规则由领域服务承担。
 *
 * <p>规则的<strong>唯一实现</strong>仍在聚合内（{@link Employee#assertNotResigned(String)}），
 * 本守卫只做委托与状态分档，避免同一条规则出现两套判断（AGENTS.md）。
 */
public class EmployeeStatusGuard {

    /**
     * 断言员工可以变更部门/团队归属。
     *
     * <p>两档判定：离职是<strong>终态</strong>，给出更明确的错误；
     * 其余非在职状态（待入职、已禁用）一律拒绝新增归属——
     * 尚未入职或已被禁用的档案不应再获得新的组织归属。
     *
     * @param employee 员工
     * @throws NexoraException 员工已离职或非在职
     */
    public void assertCanChangeAffiliation(Employee employee) {
        Objects.requireNonNull(employee, "员工不能为空");
        employee.assertNotResigned("变更部门/团队归属");
        if (employee.getStatus() != EmployeeStatus.ACTIVE) {
            throw new NexoraException(
                    OrganizationErrorCode.EMPLOYEE_NOT_ACTIVE,
                    "员工 " + employee.getEmployeeNo().value() + " 当前状态为 "
                            + employee.getStatus() + "，仅在职员工可调整部门与团队归属");
        }
    }

    /**
     * 断言员工可以变更岗位。
     *
     * @param employee 员工
     * @throws NexoraException 员工已离职
     */
    public void assertCanChangePosition(Employee employee) {
        Objects.requireNonNull(employee, "员工不能为空");
        employee.assertNotResigned("变更岗位");
    }
}
