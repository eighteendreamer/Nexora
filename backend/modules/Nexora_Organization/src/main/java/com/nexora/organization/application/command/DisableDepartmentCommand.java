package com.nexora.organization.application.command;

/**
 * 停用部门命令。
 *
 * <p>高危操作：停用会影响挂在该部门下的员工归属，因此 {@code confirmed} 必须为 true。
 * 存在下级或仍有在职员工时会被拒绝，<strong>不自动级联</strong>（设计决策 D25）。
 *
 * @param reason    停用原因，写入审计
 * @param confirmed 是否已二次确认
 */
public record DisableDepartmentCommand(String reason, boolean confirmed) {
}
