package com.nexora.organization.application.command;

/**
 * 修改部门命令。部门编码不可修改，故不在此列。
 *
 * <p>字段为 {@code null} 表示不修改该字段。
 *
 * @param name             新名称，可为 {@code null}
 * @param leaderEmployeeId 新负责人标识，可为 {@code null}
 * @param sortOrder        新排序值，可为 {@code null}
 */
public record UpdateDepartmentCommand(String name, Long leaderEmployeeId, Integer sortOrder) {
}
