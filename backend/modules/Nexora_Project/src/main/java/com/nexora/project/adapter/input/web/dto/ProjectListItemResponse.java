package com.nexora.project.adapter.input.web.dto;

import com.nexora.project.application.query.ProjectListView;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 项目列表项响应。
 *
 * <p>对应 {@code 04-api-contract.md} §2.2。字段与读模型一一对应，
 * 因此本类只做「读模型 → 响应」的搬运——<strong>不直接把读模型返回给 HTTP</strong>：
 * 读模型属于应用层，让它直接成为对外契约会让「调整读模型」变成接口不兼容的变更。
 *
 * <p><strong>{@code organizationName} / {@code leadEmployeeName} 可能为 {@code null}</strong>：
 * 组织模块不可用时它们是 {@code null}（读降级），而不是让整个列表打不开。
 * 前端应展示降级提示，而不是把 {@code null} 当成「没有企业 / 没有负责人」。
 *
 * <p><strong>{@code myRole} 只用于前端控制按钮显隐</strong>：真正的拦截在后端
 * （权限点 + 项目角色）。它不是权限判定结果。
 *
 * @param id               项目标识
 * @param code             项目编码
 * @param name             项目名称
 * @param description      描述，可为 {@code null}
 * @param organizationId   归属企业标识
 * @param organizationName 归属企业名称，组织模块不可用时为 {@code null}
 * @param status           生命周期状态
 * @param leadEmployeeId   负责人员工标识，可为 {@code null}
 * @param leadEmployeeName 负责人姓名，解析不到时为 {@code null}
 * @param startDate        计划开始日期，可为 {@code null}
 * @param targetDate       计划完成日期，可为 {@code null}
 * @param memberCount      {@code ACTIVE} 成员数
 * @param cycleCount       迭代数
 * @param milestoneCount   里程碑数
 * @param archivedAt       归档时间，未归档时为 {@code null}
 * @param createdAt        创建时间
 * @param updatedAt        更新时间
 * @param myRole           当前用户的项目角色，不是成员时为 {@code null}
 * @param governor         当前用户是否因数据范围为 {@code ALL} 而在本项目内等同
 *                         {@code OWNER}（决策 D78）。**用户级事实**，同一响应里每项相同
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record ProjectListItemResponse(
        Long id,
        String code,
        String name,
        String description,
        long organizationId,
        String organizationName,
        String status,
        Long leadEmployeeId,
        String leadEmployeeName,
        LocalDate startDate,
        LocalDate targetDate,
        long memberCount,
        long cycleCount,
        long milestoneCount,
        Instant archivedAt,
        Instant createdAt,
        Instant updatedAt,
        String myRole,
        boolean governor,
        String projectType,
        String healthStatus,
        String repoUrl) {

    @SuppressWarnings("checkstyle:ParameterNumber")
    public ProjectListItemResponse(
            Long id,
            String code,
            String name,
            String description,
            long organizationId,
            String organizationName,
            String status,
            Long leadEmployeeId,
            String leadEmployeeName,
            LocalDate startDate,
            LocalDate targetDate,
            long memberCount,
            long cycleCount,
            long milestoneCount,
            Instant archivedAt,
            Instant createdAt,
            Instant updatedAt,
            String myRole,
            boolean governor) {
        this(id, code, name, description, organizationId, organizationName, status,
                leadEmployeeId, leadEmployeeName, startDate, targetDate, memberCount,
                cycleCount, milestoneCount, archivedAt, createdAt, updatedAt, myRole, governor,
                "SCRUM", "ON_TRACK", null);
    }

    /**
     * 由读模型构造响应。
     */
    public static ProjectListItemResponse from(ProjectListView view) {
        return new ProjectListItemResponse(
                view.id(),
                view.code(),
                view.name(),
                view.description(),
                view.organizationId(),
                view.organizationName(),
                view.status(),
                view.leadEmployeeId(),
                view.leadEmployeeName(),
                view.startDate(),
                view.targetDate(),
                view.memberCount(),
                view.cycleCount(),
                view.milestoneCount(),
                view.archivedAt(),
                view.createdAt(),
                view.updatedAt(),
                view.myRole(),
                view.governor(),
                view.projectType(),
                view.healthStatus(),
                view.repoUrl());
    }
}
