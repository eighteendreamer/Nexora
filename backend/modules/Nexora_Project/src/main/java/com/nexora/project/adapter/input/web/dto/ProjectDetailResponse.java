package com.nexora.project.adapter.input.web.dto;

import com.nexora.project.application.query.ProjectDetailView;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 项目详情响应。
 *
 * <p>对应 {@code 04-api-contract.md} §2.3：<strong>与列表项同构 + 附加块</strong>。
 * 这里刻意把列表项字段<strong>摊平</strong>而不是嵌套一个 {@code item}：
 * 契约给出的是平铺 JSON（{@code {"id": ..., "customFields": [...]}}），
 * 嵌套会产出 {@code {"item": {...}}} 这种与文档不一致的形状。
 * 用 {@code @JsonUnwrapped} 可以少写 18 个字段，但注解在 record 上的行为
 * 依赖序列化库的实现细节——接口形状不该建立在那种依赖上。
 *
 * <p><strong>{@code version} 必须返回</strong>：更新接口需要它做乐观锁（§2.4）。
 * 不返回会让调用方无法更新——这是一个「接口看起来完整、实际不可用」的缺口。
 *
 * <p><strong>详情不聚合迭代 / 里程碑 / 标签 / 视图</strong>（§2.3）：它们各有独立接口。
 * 一个项目可能有上百个成员与几十个迭代，一次性返回会让详情接口变成最慢的接口。
 *
 * <p><strong>{@code governor} 必须返回</strong>：后端按治理者规则（决策 D78）放行写操作，
 * 而前端只能按 {@code myRole} 显隐按钮。缺了这个标记，租户管理员 / 平台方在
 * <strong>自己有权操作的项目里，所有写操作按钮都点不动且没有任何错误信息</strong>
 * （缺陷 O-25——「界面挡住后端允许的操作」，比反向更隐蔽）。
 *
 * <p><strong>不要把它折叠进 {@code myRole}</strong>：{@code myRole} 表示
 * 「成员表里的角色」，{@code governor} 表示「因数据范围为 {@code ALL} 而等同
 * {@code OWNER}」。两者含义不同，合并会让前端无法区分「真的是成员」与
 * 「被治理者规则放行」，也会让「我的角色」这一展示项失真。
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
 * @param myRole           当前用户在<strong>成员表</strong>里的项目角色，不是成员时为 {@code null}
 * @param governor         当前用户是否因数据范围为 {@code ALL} 而在本项目内等同 {@code OWNER}
 * @param customFields     自定义字段（定义 + 取值），只含启用中的定义
 * @param members          项目成员
 * @param docLinks         文档链接
 * @param version          乐观锁版本
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record ProjectDetailResponse(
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
        List<ProjectCustomFieldResponse> customFields,
        List<ProjectMemberResponse> members,
        List<ProjectDocLinkResponse> docLinks,
        long version,
        String projectType,
        String healthStatus,
        String repoUrl) {

    @SuppressWarnings("checkstyle:ParameterNumber")
    public ProjectDetailResponse(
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
            List<ProjectCustomFieldResponse> customFields,
            List<ProjectMemberResponse> members,
            List<ProjectDocLinkResponse> docLinks,
            long version) {
        this(id, code, name, description, organizationId, organizationName, status,
                leadEmployeeId, leadEmployeeName, startDate, targetDate, memberCount,
                cycleCount, milestoneCount, archivedAt, createdAt, updatedAt, myRole, governor,
                customFields, members, docLinks, version, "SCRUM", "ON_TRACK", null);
    }

    /**
     * 由详情读模型构造响应。
     */
    public static ProjectDetailResponse from(ProjectDetailView view) {
        var item = view.item();
        return new ProjectDetailResponse(
                item.id(),
                item.code(),
                item.name(),
                item.description(),
                item.organizationId(),
                item.organizationName(),
                item.status(),
                item.leadEmployeeId(),
                item.leadEmployeeName(),
                item.startDate(),
                item.targetDate(),
                item.memberCount(),
                item.cycleCount(),
                item.milestoneCount(),
                item.archivedAt(),
                item.createdAt(),
                item.updatedAt(),
                item.myRole(),
                view.governor(),
                view.customFields().stream().map(ProjectCustomFieldResponse::from).toList(),
                view.members().stream().map(ProjectMemberResponse::from).toList(),
                view.docLinks().stream().map(ProjectDocLinkResponse::from).toList(),
                view.version(),
                item.projectType(),
                item.healthStatus(),
                item.repoUrl());
    }
}
