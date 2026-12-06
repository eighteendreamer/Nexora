package com.nexora.requirement.application.query;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 需求详情读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §3.3。
 *
 * <table border="1">
 *   <caption>几个必须解释的字段</caption>
 *   <tr><th>字段</th><th>说明</th></tr>
 *   <tr><td>{@code priorityLabel}</td>
 *       <td>优先级的中文名（由 M04 字典翻译）。<strong>M04 不可用时为 {@code null}</strong>
 *           + {@code degradations}</td></tr>
 *   <tr><td>{@code customFields} + {@code customFieldDefinitions}</td>
 *       <td><strong>两者一起返回</strong>（§3.3.1）：一次请求拿到「定义 + 值」，
 *           且 GET 与 PUT 的形状对称（都是 {@code {定义id: 值}}）</td></tr>
 *   <tr><td>{@code allowedActions}</td>
 *       <td>当前状态下允许的动作清单，由 {@code RequirementStatusPolicy.allowedActions}
 *           生成。<strong>前端不判断状态</strong>——自己维护一份流转表必然与后端漂移</td></tr>
 *   <tr><td>{@code myRole}</td>
 *       <td>当前用户在该需求所属项目内的角色。<strong>必须由后端给出</strong>，
 *           前端不得从成员列表里自行推断</td></tr>
 *   <tr><td>{@code asGovernor}</td>
 *       <td>当前用户是否以治理者身份访问（数据范围 {@code ALL}）</td></tr>
 *   <tr><td>{@code version}</td>
 *       <td>乐观锁版本。<strong>{@code PATCH} 时必须回传</strong></td></tr>
 * </table>
 *
 * @param id                     需求标识
 * @param code                   需求编码
 * @param title                  标题
 * @param description            正文，可为 {@code null}
 * @param status                 状态
 * @param requirementType        类型
 * @param priority               优先级编码，可为 {@code null}
 * @param priorityLabel          优先级标签，可为 {@code null}
 * @param projectId              所属项目标识，可为 {@code null}
 * @param projectName            项目名，可为 {@code null}
 * @param parentId               父需求标识，可为 {@code null}
 * @param path                   物化路径
 * @param depth                  深度
 * @param ownerEmployeeId        负责人员工标识，可为 {@code null}
 * @param ownerName              负责人姓名，可为 {@code null}
 * @param dueDate                截止日期，可为 {@code null}
 * @param createdBy              创建人账号标识，可为 {@code null}
 * @param createdByEmployeeId    创建人员工标识，可为 {@code null}
 * @param createdByName          创建人姓名，可为 {@code null}
 * @param submittedAt            首次提交时间，可为 {@code null}
 * @param approvedAt             批准时间，可为 {@code null}
 * @param rejectReason           驳回理由，可为 {@code null}
 * @param completedAt            完成时间，可为 {@code null}
 * @param cancelledAt            取消时间，可为 {@code null}
 * @param cancelledReason        取消理由，可为 {@code null}
 * @param customFields           字段标识 → 取值
 * @param customFieldDefinitions 字段定义
 * @param allowedActions         当前状态允许的动作清单
 * @param myRole                 当前用户的项目角色名
 * @param asGovernor             是否以治理者身份访问
 * @param canReview              **当前用户是否可以评审**（四眼原则的判定结果，决策 D99）
 * @param version                乐观锁版本
 * @param createdAt              创建时间
 * @param updatedAt              更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record RequirementDetailView(
        Long id,
        String code,
        String title,
        String description,
        String status,
        String requirementType,
        String priority,
        String priorityLabel,
        Long projectId,
        String projectName,
        Long parentId,
        String path,
        int depth,
        Long ownerEmployeeId,
        String ownerName,
        LocalDate dueDate,
        String createdBy,
        Long createdByEmployeeId,
        String createdByName,
        Instant submittedAt,
        Instant approvedAt,
        String rejectReason,
        Instant completedAt,
        Instant cancelledAt,
        String cancelledReason,
        java.util.Map<String, String> customFields,
        List<RequirementCustomFieldDefinitionView> customFieldDefinitions,
        List<String> allowedActions,
        String myRole,
        boolean asGovernor,
        boolean canReview,
        long version,
        Instant createdAt,
        Instant updatedAt,
        String acceptanceCriteria,
        Integer storyPoints) {

    /** 兼容旧 34 参构造。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public RequirementDetailView(
            Long id,
            String code,
            String title,
            String description,
            String status,
            String requirementType,
            String priority,
            String priorityLabel,
            Long projectId,
            String projectName,
            Long parentId,
            String path,
            int depth,
            Long ownerEmployeeId,
            String ownerName,
            LocalDate dueDate,
            String createdBy,
            Long createdByEmployeeId,
            String createdByName,
            Instant submittedAt,
            Instant approvedAt,
            String rejectReason,
            Instant completedAt,
            Instant cancelledAt,
            String cancelledReason,
            java.util.Map<String, String> customFields,
            List<RequirementCustomFieldDefinitionView> customFieldDefinitions,
            List<String> allowedActions,
            String myRole,
            boolean asGovernor,
            boolean canReview,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        this(id, code, title, description, status, requirementType, priority, priorityLabel,
                projectId, projectName, parentId, path, depth, ownerEmployeeId, ownerName,
                dueDate, createdBy, createdByEmployeeId, createdByName, submittedAt, approvedAt,
                rejectReason, completedAt, cancelledAt, cancelledReason, customFields,
                customFieldDefinitions, allowedActions, myRole, asGovernor, canReview, version,
                createdAt, updatedAt, null, null);
    }
}
