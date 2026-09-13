package com.nexora.organization.application.command;

/**
 * 移动部门命令。
 *
 * <p>高危操作：移动会重建整棵子树的 {@code path} 与 {@code level}，
 * 一次误操作可能让几十个部门的层级关系错乱，因此 {@code confirmed} 必须为 true。
 *
 * @param newParentId 新上级部门标识，{@code null} 表示移动到根层级
 * @param reason      移动原因，写入审计
 * @param confirmed   是否已二次确认
 */
public record MoveDepartmentCommand(Long newParentId, String reason, boolean confirmed) {
}
