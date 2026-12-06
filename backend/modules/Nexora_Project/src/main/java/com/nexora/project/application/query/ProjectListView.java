package com.nexora.project.application.query;

import com.nexora.project.domain.model.Project;
import com.nexora.project.domain.model.ProjectRole;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 项目列表读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §2.2 的响应项。它<strong>不是领域对象</strong>：
 * 其中 {@code organizationName} / {@code leadEmployeeName} 来自 M02，
 * {@code memberCount} / {@code cycleCount} / {@code milestoneCount} 是派生计数，
 * {@code myRole} 取决于「谁在看」——把它们塞进 {@link Project} 会让聚合带上查询上下文。
 *
 * <p><strong>{@code description} 只在列表项里出现一次</strong>（§2.2 的示例含它）。
 * 它是最长 2000 字符的自由文本，列表页其实只用它做「一行摘要」；
 * 这里保留是因为契约明确列出，而删掉字段是接口不兼容的变更。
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
 * @param cycleCount       迭代数（未删除的全部迭代）
 * @param milestoneCount   里程碑数
 * @param archivedAt       归档时间，未归档时为 {@code null}
 * @param createdAt        创建时间
 * @param updatedAt        更新时间
 * @param myRole           当前用户在该项目的角色名；不是成员时为 {@code null}
 * @param governor         当前用户是否因数据范围为 {@code ALL} 而在<strong>所有</strong>
 *                         项目内等同 {@code OWNER}（决策 D78）。**它是用户级事实**，
 *                         因此同一响应里每一项的值必然相同——保留在列表项里是为了
 *                         让前端不必再去调一次详情接口（O-25 遗留）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record ProjectListView(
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
    public ProjectListView(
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
                Project.DEFAULT_PROJECT_TYPE, Project.DEFAULT_HEALTH_STATUS, null);
    }

    /**
     * 由项目聚合构造读模型。
     */
    public static ProjectListView of(
            Project project,
            String organizationName,
            String leadEmployeeName,
            long memberCount,
            long cycleCount,
            long milestoneCount,
            ProjectRole myRole,
            boolean governor) {
        return new ProjectListView(
                project.id(),
                project.code().value(),
                project.name().value(),
                project.description(),
                project.organizationId(),
                organizationName,
                project.status().name(),
                project.leadEmployeeId(),
                leadEmployeeName,
                project.startDate(),
                project.targetDate(),
                memberCount,
                cycleCount,
                milestoneCount,
                project.archivedAt(),
                project.createdAt(),
                project.updatedAt(),
                myRole == null ? null : myRole.name(),
                governor,
                project.projectType(),
                project.healthStatus(),
                project.repoUrl());
    }
}
