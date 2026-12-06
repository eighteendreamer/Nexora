package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskDetailView;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 任务详情响应。
 *
 * <p>对应 {@code 04-api-contract.md} §3.3。创建（§3.1）、更新（§3.4）、
 * 改类型（§3.5）、分配负责人（§3.6）都返回它——「写接口返回详情」让前端
 * 不需要在写成功后补一次读（契约 §3.1 的理由）。
 *
 * <p><strong>四个字段必须逐条讲清</strong>（契约 §3.3）：
 *
 * <table border="1">
 *   <caption>前端做判定所依赖的四个字段</caption>
 *   <tr><th>字段</th><th>含义</th><th>不返回的后果</th></tr>
 *   <tr><td>{@code allowedActions}</td>
 *       <td>后端算出的允许动作（{@code start} / {@code submit-review} /
 *           {@code complete} / {@code request-changes} / {@code cancel} /
 *           {@code reopen} / {@code verify}）</td>
 *       <td>前端自己判断状态 → 与后端漂移（{@code 00-scope} §四第 5 条）</td></tr>
 *   <tr><td>{@code governor}</td>
 *       <td>数据范围 {@code ALL} 的用户在项目内被视作<strong>隐式 OWNER</strong></td>
 *       <td><strong>O-25 的根因</strong>：界面挡住后端允许的操作</td></tr>
 *   <tr><td>{@code myRole}</td>
 *       <td>项目角色（{@code OWNER} / {@code MEMBER} / {@code VIEWER}）；
 *           非成员与治理者均为 {@code null}</td>
 *       <td>治理者的 {@code myRole} 也是 {@code null}，因此判断「能否作为 OWNER 操作」
 *           必须用 {@code myRole} <strong>与</strong> {@code governor} 两者</td></tr>
 *   <tr><td>{@code projectWritable}</td>
 *       <td>项目未归档</td>
 *       <td>{@code false} 时前端应把所有写按钮置灰（后端也会拒）</td></tr>
 * </table>
 *
 * <p><strong>{@code assigneeActive} 只在详情返回</strong>：列表接口不返回它，
 * 因为列表要批量调 {@code membersOf}，会引入 N+1（契约 §3.3）。
 *
 * <p><strong>{@code description} 在详情里、不在列表里</strong>：它是长文本
 * （{@code varchar(20000)}），只有详情页需要完整内容。
 *
 * @param id                   任务标识
 * @param tenantId             租户标识
 * @param projectId            所属项目标识
 * @param code                 任务编码
 * @param title                标题
 * @param description          描述，可为 {@code null}
 * @param taskType             类型
 * @param status               状态
 * @param priority             优先级编码，可为 {@code null}
 * @param parentId             父任务标识，可为 {@code null}
 * @param path                 物化路径
 * @param depth                深度（0-based）
 * @param assigneeEmployeeId   负责人员工标识，可为 {@code null}
 * @param reporterEmployeeId   报告人员工标识，可为 {@code null}
 * @param cycleId              迭代标识，可为 {@code null}
 * @param dueDate              截止日期，可为 {@code null}
 * @param estimatedHours       预估工时，可为 {@code null}
 * @param actualHours          实际工时（工时求和），无记录时为 {@code null}
 * @param completedAt          完成时间，可为 {@code null}
 * @param cancelledAt          取消时间，可为 {@code null}
 * @param cancelledReason      取消理由，可为 {@code null}
 * @param reopenedAt           重开时间，可为 {@code null}
 * @param reopenReason         重开理由，可为 {@code null}
 * @param verifiedAt           确认时间，可为 {@code null}
 * @param verifiedByEmployeeId 确认人员工标识，可为 {@code null}
 * @param version              乐观锁版本
 * @param createdAt            创建时间
 * @param createdBy            创建人账号标识
 * @param updatedAt            更新时间
 * @param updatedBy            更新人账号标识
 * @param allowedActions       当前状态允许的流转动作（后端算出，前端只渲染）
 * @param governor             当前用户是否为该项目的治理者（隐式 OWNER）
 * @param myRole               项目角色名，非成员或治理者为 {@code null}
 * @param projectWritable      项目是否可写（未归档）
 * @param assigneeActive       负责人是否仍是项目 ACTIVE 成员
 * @param labels               标签列表（含「已删除」占位）
 * @param requirements         关联需求列表
 * @param childCount           直接子任务数
 * @param commentCount         评论数
 * @param attachmentCount      附件数
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record TaskDetailResponse(
        long id,
        long tenantId,
        long projectId,
        String code,
        String title,
        String description,
        String taskType,
        String status,
        String priority,
        Long parentId,
        String path,
        int depth,
        Long assigneeEmployeeId,
        Long reporterEmployeeId,
        Long cycleId,
        LocalDate dueDate,
        BigDecimal estimatedHours,
        BigDecimal actualHours,
        Instant completedAt,
        Instant cancelledAt,
        String cancelledReason,
        Instant reopenedAt,
        String reopenReason,
        Instant verifiedAt,
        Long verifiedByEmployeeId,
        long version,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        String updatedBy,
        List<String> allowedActions,
        boolean governor,
        String myRole,
        boolean projectWritable,
        boolean assigneeActive,
        List<TaskLabelResponse> labels,
        List<TaskRequirementResponse> requirements,
        int childCount,
        long commentCount,
        int attachmentCount,
        String severity,
        String resolution,
        String environment,
        String reproductionSteps,
        Integer storyPoints) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TaskDetailResponse from(TaskDetailView view) {
        return new TaskDetailResponse(
                view.id(),
                view.tenantId(),
                view.projectId(),
                view.code(),
                view.title(),
                view.description(),
                view.taskType(),
                view.status(),
                view.priority(),
                view.parentId(),
                view.path(),
                view.depth(),
                view.assigneeEmployeeId(),
                view.reporterEmployeeId(),
                view.cycleId(),
                view.dueDate(),
                view.estimatedHours(),
                view.actualHours(),
                view.completedAt(),
                view.cancelledAt(),
                view.cancelledReason(),
                view.reopenedAt(),
                view.reopenReason(),
                view.verifiedAt(),
                view.verifiedByEmployeeId(),
                view.version(),
                view.createdAt(),
                view.createdBy(),
                view.updatedAt(),
                view.updatedBy(),
                view.allowedActions(),
                view.governor(),
                view.myRole(),
                view.projectWritable(),
                view.assigneeActive(),
                view.labels().stream().map(TaskLabelResponse::from).toList(),
                view.requirements().stream().map(TaskRequirementResponse::from).toList(),
                view.childCount(),
                view.commentCount(),
                view.attachmentCount(),
                view.severity(),
                view.resolution(),
                view.environment(),
                view.reproductionSteps(),
                view.storyPoints());
    }
}
