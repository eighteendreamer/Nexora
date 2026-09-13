package com.nexora.organization.adapter.input.web.dto;

import com.nexora.organization.application.query.DepartmentTreeNode;
import java.util.List;

/**
 * 部门树节点响应。
 *
 * <p>对应 {@code 04-api-contract.md} §3.1 的嵌套结构（设计决策 D24）。
 * 负责人以 {@code { employeeId, name }} 内联返回，避免前端为每个节点
 * 再发一次员工查询。
 *
 * @param id               部门标识
 * @param code             部门编码
 * @param name             部门名称
 * @param level            层级，根部门为 1
 * @param parentId         上级部门标识，根部门为空
 * @param leader           负责人，可为空
 * @param sortOrder        同级排序值
 * @param status           部门状态
 * @param children         直接下级节点
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record DepartmentTreeResponse(
        Long id,
        String code,
        String name,
        int level,
        Long parentId,
        LeaderResponse leader,
        int sortOrder,
        String status,
        List<DepartmentTreeResponse> children) {

    public DepartmentTreeResponse {
        children = children == null ? List.of() : List.copyOf(children);
    }

    /**
     * 部门负责人。
     *
     * @param employeeId 员工标识
     * @param name       姓名，解析不到时为 {@code null}
     */
    public record LeaderResponse(Long employeeId, String name) {
    }

    /**
     * 由读模型递归转换。
     *
     * @param node 树节点读模型
     * @return 响应 DTO
     */
    public static DepartmentTreeResponse from(DepartmentTreeNode node) {
        LeaderResponse leader = node.leaderEmployeeId() == null
                ? null
                : new LeaderResponse(node.leaderEmployeeId(), node.leaderName());
        return new DepartmentTreeResponse(
                node.id(),
                node.code(),
                node.name(),
                node.level(),
                node.parentId(),
                leader,
                node.sortOrder(),
                node.status(),
                node.children().stream().map(DepartmentTreeResponse::from).toList());
    }
}
