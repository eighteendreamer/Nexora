package com.nexora.organization.adapter.input.web.dto;

import com.nexora.organization.domain.model.Department;

/**
 * 部门响应（扁平）。
 *
 * @param id               部门标识
 * @param code             部门编码
 * @param name             部门名称
 * @param parentId         上级部门标识，根部门为空
 * @param path             物化路径，形如 {@code /1/5/}
 * @param level            层级，根部门为 1
 * @param leaderEmployeeId 负责人员工标识，可为空
 * @param sortOrder        同级排序值
 * @param status           部门状态
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record DepartmentResponse(
        Long id,
        String code,
        String name,
        Long parentId,
        String path,
        int level,
        Long leaderEmployeeId,
        int sortOrder,
        String status) {

    /**
     * 由领域对象转换。
     *
     * @param department 部门聚合
     * @return 响应 DTO
     */
    public static DepartmentResponse from(Department department) {
        return new DepartmentResponse(
                department.getId(),
                department.getCode().value(),
                department.getName().value(),
                department.getParentId(),
                department.getPath().value(),
                department.getLevel(),
                department.getLeaderEmployeeId(),
                department.getSortOrder(),
                department.getStatus().name());
    }
}
