package com.nexora.organization.domain.repository;

import com.nexora.organization.domain.model.EmployeeStatus;

/**
 * 员工列表查询条件。
 *
 * <p>作为领域层的查询对象而非把筛选参数逐个摊在仓储方法签名上：
 * 后续增加筛选维度时不会破坏既有调用方（AGENTS.md：不为当前不需要的
 * 通用性买单，但也不让可预期的扩展点变成签名破坏）。
 *
 * @param status       员工状态筛选，为 {@code null} 表示不筛选
 * @param departmentId 部门筛选，为 {@code null} 表示不筛选；命中该部门下的员工
 * @param teamId       团队筛选，为 {@code null} 表示不筛选
 * @param keyword      关键字，匹配工号或姓名，为 {@code null} 表示不筛选
 */
public record EmployeeQuery(
        EmployeeStatus status, Long departmentId, Long teamId, String keyword) {
}
