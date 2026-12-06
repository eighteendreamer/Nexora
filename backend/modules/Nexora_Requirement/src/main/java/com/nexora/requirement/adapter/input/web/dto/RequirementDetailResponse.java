package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.query.RequirementDetailView;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 需求详情响应。
 *
 * <p>对应 {@code 04-api-contract.md} §3.3。
 *
 * <p><strong>{@code customFields} 与 {@code customFieldDefinitions} 一起返回</strong>
 * （契约 §3.3.1）：一次请求拿到「定义 + 值」，且 GET 与 PUT 的形状对称
 * （都是 {@code {定义id: 值}}）。{@code values} 的键是字段标识的字符串形式。
 *
 * <p><strong>{@code allowedActions} 由后端给出</strong>：前端<strong>不判断状态</strong>
 * ——自己维护一份流转表必然与后端漂移。
 *
 * <p><strong>{@code myRole} / {@code asGovernor} 由后端给出</strong>：
 * 前端不得从成员列表里自行推断「我是谁」。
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
 * @param canReview              **当前用户是否可以评审**（四眼原则判定结果）
 *
 * <p><strong>为什么必须有它（决策 D99 / `07-ui-pages.md` §4）</strong>：四眼原则
 * （需求创建者不能批准/驳回自己创建的需求）的判定在<b>服务端</b>
 * （{@link com.nexora.requirement.domain.service.RequirementReviewPolicy}），
 * 而前端**拿不到**「当前用户的员工 id」，无从自行判断。
 * 少了这个字段，创建者会看到一个<b>可以点</b>的「批准」按钮，点了才收到 403 ——
 * 而那是一个「<b>看起来像 Bug 的失败</b>」。
 * ⇒ 与 {@code allowedActions} / {@code myRole} / {@code asGovernor} 同一原则：
 * <b>「我能不能做这件事」由后端算好，前端不猜</b>。
 * @param version                乐观锁版本
 * @param createdAt              创建时间
 * @param updatedAt              更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record RequirementDetailResponse(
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
        Map<String, String> customFields,
        List<CustomFieldDefinitionResponse> customFieldDefinitions,
        List<String> allowedActions,
        String myRole,
        boolean asGovernor,
        boolean canReview,
        long version,
        Instant createdAt,
        Instant updatedAt,
        String acceptanceCriteria,
        Integer storyPoints) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static RequirementDetailResponse from(RequirementDetailView view) {
        return new RequirementDetailResponse(
                view.id(),
                view.code(),
                view.title(),
                view.description(),
                view.status(),
                view.requirementType(),
                view.priority(),
                view.priorityLabel(),
                view.projectId(),
                view.projectName(),
                view.parentId(),
                view.path(),
                view.depth(),
                view.ownerEmployeeId(),
                view.ownerName(),
                view.dueDate(),
                view.createdBy(),
                view.createdByEmployeeId(),
                view.createdByName(),
                view.submittedAt(),
                view.approvedAt(),
                view.rejectReason(),
                view.completedAt(),
                view.cancelledAt(),
                view.cancelledReason(),
                view.customFields(),
                view.customFieldDefinitions().stream()
                        .map(CustomFieldDefinitionResponse::from)
                        .toList(),
                view.allowedActions(),
                view.myRole(),
                view.asGovernor(),
                view.canReview(),
                view.version(),
                view.createdAt(),
                view.updatedAt(),
                view.acceptanceCriteria(),
                view.storyPoints());
    }
}
