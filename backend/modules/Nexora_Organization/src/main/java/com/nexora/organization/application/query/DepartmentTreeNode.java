package com.nexora.organization.application.query;

import com.nexora.organization.domain.model.Department;
import java.util.List;

/**
 * 部门树节点读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §3.1（决策 D24）：树由<strong>后端组装</strong>，
 * 前端拿到的是嵌套结构而非扁平列表。组装依据是物化路径与层级，
 * 一次查询即可完成，不需要逐层递归打库。
 *
 * <p>负责人姓名在树里内联返回（{@code leader.name}），避免前端为每个节点
 * 再发一次员工查询——这是 N+1 的典型来源。
 *
 * @param id               部门标识
 * @param code             部门编码
 * @param name             部门名称
 * @param level            层级，根部门为 1
 * @param parentId         上级部门标识，根部门为 {@code null}
 * @param leaderEmployeeId 负责人员工标识，可为 {@code null}
 * @param leaderName       负责人姓名，可为 {@code null}
 * @param sortOrder        同级排序值
 * @param status           部门状态
 * @param children         直接下级节点
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record DepartmentTreeNode(
        Long id,
        String code,
        String name,
        int level,
        Long parentId,
        Long leaderEmployeeId,
        String leaderName,
        int sortOrder,
        String status,
        List<DepartmentTreeNode> children) {

    public DepartmentTreeNode {
        children = children == null ? List.of() : List.copyOf(children);
    }

    /**
     * 由部门聚合构造叶子节点（无下级）。
     *
     * @param department 部门聚合
     * @param leaderName 负责人姓名，可为 {@code null}
     * @return 树节点
     */
    public static DepartmentTreeNode leaf(Department department, String leaderName) {
        return new DepartmentTreeNode(
                department.getId(),
                department.getCode().value(),
                department.getName().value(),
                department.getLevel(),
                department.getParentId(),
                department.getLeaderEmployeeId(),
                leaderName,
                department.getSortOrder(),
                department.getStatus().name(),
                List.of());
    }

    /**
     * 由部门聚合与已组装好的下级构造分支节点。
     *
     * @param department 部门聚合
     * @param leaderName 负责人姓名，可为 {@code null}
     * @param children   直接下级节点
     * @return 树节点
     */
    public static DepartmentTreeNode branch(
            Department department, String leaderName, List<DepartmentTreeNode> children) {
        return new DepartmentTreeNode(
                department.getId(),
                department.getCode().value(),
                department.getName().value(),
                department.getLevel(),
                department.getParentId(),
                department.getLeaderEmployeeId(),
                leaderName,
                department.getSortOrder(),
                department.getStatus().name(),
                children);
    }
}
