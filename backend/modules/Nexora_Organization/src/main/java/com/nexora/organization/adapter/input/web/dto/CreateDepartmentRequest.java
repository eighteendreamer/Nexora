package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 创建部门请求。
 *
 * @param parentId         上级部门标识，为空表示创建根部门
 * @param code             部门编码，企业内唯一
 * @param name             部门名称
 * @param leaderEmployeeId 负责人员工标识，可为空
 * @param sortOrder        同级排序值，为空按 0 处理
 */
public record CreateDepartmentRequest(
        Long parentId,
        @NotBlank(message = "部门编码不能为空")
                @Pattern(regexp = "^[A-Za-z0-9_-]{1,32}$", message = "部门编码格式不合法")
                String code,
        @NotBlank(message = "部门名称不能为空")
                @Size(max = 64, message = "部门名称不能超过 64 个字符")
                String name,
        Long leaderEmployeeId,
        @PositiveOrZero(message = "排序值不能为负数") Integer sortOrder) {
}
