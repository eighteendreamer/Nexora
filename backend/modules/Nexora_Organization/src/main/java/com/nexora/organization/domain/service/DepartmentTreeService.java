package com.nexora.organization.domain.service;

import com.nexora.organization.domain.model.Department;
import com.nexora.organization.domain.model.DepartmentPath;
import com.nexora.organization.domain.repository.DepartmentRepository;
import java.util.List;
import java.util.Objects;

/**
 * 部门树领域服务。
 *
 * <p>对应 {@code 02-domain-model.md} §12。职责有两项：
 * <ol>
 *   <li>计算移动/创建后的新 {@code path} 与 {@code level}——不变式需要父节点信息，
 *       因此不能在聚合内完成；</li>
 *   <li>移动部门时<strong>重建整棵子树</strong>的路径与层级。</li>
 * </ol>
 *
 * <p>这是本模块唯一「低频但需保证一致性」的操作：移动一个部门可能牵动几十个
 * 后代节点的 {@code path}，必须在一个事务内完成（{@code 01-module-design.md} §7）。
 * 成环校验委托给 {@link DepartmentCyclePolicy}，并在本服务内调用，
 * 保证调用方无法绕过。
 */
public class DepartmentTreeService {

    private final DepartmentRepository departmentRepository;
    private final DepartmentCyclePolicy cyclePolicy;

    public DepartmentTreeService(
            DepartmentRepository departmentRepository, DepartmentCyclePolicy cyclePolicy) {
        this.departmentRepository =
                Objects.requireNonNull(departmentRepository, "部门仓储不能为空");
        this.cyclePolicy = Objects.requireNonNull(cyclePolicy, "成环策略不能为空");
    }

    /**
     * 计算部门的物化路径。
     *
     * <p>根部门为 {@code /{id}/}，子部门为「父路径 + 自身主键 + {@code /}」。
     * 由于需要自身主键，本方法只在部门持久化回填主键后调用。
     *
     * @param parent       上级部门，{@code null} 表示根部门
     * @param departmentId 自身主键
     * @return 物化路径
     */
    public DepartmentPath pathFor(Department parent, long departmentId) {
        return parent == null
                ? DepartmentPath.root(departmentId)
                : DepartmentPath.childOf(parent.getPath(), departmentId);
    }

    /**
     * 计算部门层级：根为 1，子部门为父层级加一。
     *
     * @param parent 上级部门，{@code null} 表示根部门
     * @return 层级
     */
    public int levelFor(Department parent) {
        return parent == null ? 1 : parent.getLevel() + 1;
    }

    /**
     * 移动部门并重建整棵子树的路径与层级。
     *
     * <p>执行顺序刻意如此：先按<strong>旧路径</strong>取出子树（此时数据尚未变更，
     * 前缀匹配结果可靠），再修改被移动部门本身，最后逐个重建后代。
     *
     * @param department 待移动的部门
     * @param newParent  新上级部门，{@code null} 表示移动到根层级
     * @param operatorId 操作人
     * @throws com.nexora.core.common.exception.NexoraException 目标上级是自身或自身后代
     */
    public void moveTo(Department department, Department newParent, String operatorId) {
        Long departmentId = department.getId();
        if (departmentId == null) {
            throw new IllegalStateException("部门尚未持久化，无法移动");
        }
        Long newParentId = newParent == null ? null : newParent.getId();
        cyclePolicy.assertMovable(department, newParentId);

        DepartmentPath oldPath = department.getPath();
        int oldLevel = department.getLevel();
        List<Department> subtree = departmentRepository.findSubtree(
                department.getTenantId(), department.getOrganizationId(), oldPath);

        DepartmentPath newPath = pathFor(newParent, departmentId);
        int newLevel = levelFor(newParent);
        department.moveTo(newParentId, newPath, newLevel, operatorId);

        int levelDelta = newLevel - oldLevel;
        for (Department descendant : subtree) {
            if (descendant.getId().equals(departmentId)) {
                continue;
            }
            descendant.relocateSubtree(
                    descendant.getPath().replacePrefix(oldPath, newPath),
                    descendant.getLevel() + levelDelta,
                    operatorId);
            departmentRepository.save(descendant);
        }
        departmentRepository.save(department);
    }
}
