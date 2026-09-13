package com.nexora.organization.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.model.Department;
import com.nexora.organization.domain.repository.DepartmentRepository;
import java.util.List;
import java.util.Objects;

/**
 * 部门成环防护策略。
 *
 * <p>对应 {@code 02-domain-model.md} §12。为什么是领域服务而不是聚合内方法：
 * 判断「新父节点是否是自己或自己的后代」需要查询后代集合，跨越了单个聚合边界。
 *
 * <p>部门树成环<strong>不会立即报错</strong>，而是在「查子树」时静默返回错误结果
 * 或陷入死循环，是典型的难排查问题（{@code 09-test-plan.md} §2.2），
 * 因此这条规则必须显式前置校验，不能依赖查询时兜底。
 */
public class DepartmentCyclePolicy {

    private final DepartmentRepository departmentRepository;

    public DepartmentCyclePolicy(DepartmentRepository departmentRepository) {
        this.departmentRepository =
                Objects.requireNonNull(departmentRepository, "部门仓储不能为空");
    }

    /**
     * 断言部门可以移动到指定上级之下。
     *
     * @param department  待移动的部门
     * @param newParentId 新上级部门标识，{@code null} 表示移动到根层级
     * @throws NexoraException 目标上级是自身或自身后代
     */
    public void assertMovable(Department department, Long newParentId) {
        if (newParentId == null) {
            return;
        }
        Long departmentId = department.getId();
        if (departmentId == null) {
            throw new IllegalStateException("部门尚未持久化，无法校验移动的成环风险");
        }
        if (newParentId.equals(departmentId)) {
            throw new NexoraException(
                    OrganizationErrorCode.DEPARTMENT_CYCLE,
                    "部门 " + departmentId + " 不能移动到自身之下");
        }

        List<Department> subtree = departmentRepository.findSubtree(
                department.getTenantId(), department.getOrganizationId(), department.getPath());
        boolean newParentIsDescendant = subtree.stream()
                .map(Department::getId)
                .anyMatch(id -> id.equals(newParentId));
        if (newParentIsDescendant) {
            throw new NexoraException(
                    OrganizationErrorCode.DEPARTMENT_CYCLE,
                    "部门 " + departmentId + " 不能移动到自身后代 " + newParentId + " 之下，"
                            + "否则部门树会成环");
        }
    }
}
