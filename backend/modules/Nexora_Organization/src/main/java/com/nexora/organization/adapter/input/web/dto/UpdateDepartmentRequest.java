package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 修改部门请求。
 *
 * <p>为 {@code null} 的字段视为「未提供」而保持原值（PATCH 语义）。
 * 部门编码不可修改：它是对外引用键。
 *
 * @param name             部门名称，可为空表示不修改
 * @param leaderEmployeeId 负责人员工标识，可为空表示不修改
 * @param sortOrder        同级排序值，可为空表示不修改
 */
public record UpdateDepartmentRequest(
        @Size(max = 64, message = "部门名称不能超过 64 个字符") String name,
        Long leaderEmployeeId,
        @PositiveOrZero(message = "排序值不能为负数") Integer sortOrder) {
}
