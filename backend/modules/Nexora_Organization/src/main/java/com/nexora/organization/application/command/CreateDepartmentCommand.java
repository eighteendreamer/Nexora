package com.nexora.organization.application.command;

/**
 * 创建部门命令。
 *
 * @param parentId         上级部门标识，{@code null} 表示创建根部门
 * @param code             部门编码，企业内唯一
 * @param name             部门名称
 * @param leaderEmployeeId 部门负责人标识，可为 {@code null}
 * @param sortOrder        同级排序，可为 {@code null} 表示取 0
 */
public record CreateDepartmentCommand(
        Long parentId, String code, String name, Long leaderEmployeeId, Integer sortOrder) {
}
