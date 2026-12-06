package com.nexora.task.application.query;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 任务详情读模型（创建响应 / 详情接口 / 更新响应共用）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.3。<strong>四个必须逐条讲清的字段</strong>：
 *
 * <table border="1">
 *   <caption>四个前端判定依赖的字段</caption>
 *   <tr><th>字段</th><th>说明</th></tr>
 *   <tr><td>{@code allowedActions}</td>
 *       <td><strong>后端算出的允许动作</strong>。取值 = {@code start} /
 *           {@code submit-review} / {@code complete} / {@code request-changes} /
 *           {@code cancel} / {@code reopen} / {@code verify}。
 *           <strong>前端不得自己判断状态</strong></td></tr>
 *   <tr><td>{@code governor}</td>
 *       <td><strong>数据范围 {@code ALL} 的用户在项目内被视作隐式 OWNER</strong>
 *           （M06 决策 D78 + O-25 的修复）。<strong>前端必须拿到它才能正确放开按钮</strong></td></tr>
 *   <tr><td>{@code myRole}</td>
 *       <td>项目角色（{@code OWNER} / {@code MEMBER} / {@code VIEWER}）；
 *           <strong>非成员为 {@code null}</strong>；<strong>治理者也为 {@code null}</strong>
 *           （M06 的 {@code projectRoleOf} 对治理者返回空——「本门面只回答
 *           『成员表里是什么』」）。<strong>因此前端判断「能否作为 OWNER 操作」
 *           必须用 {@code myRole} + {@code governor} 两者</strong></td></tr>
 *   <tr><td>{@code projectWritable}</td>
 *       <td>项目未归档。<strong>{@code false} 时前端应把所有写按钮置灰</strong>
 *           （后端也会拒）</td></tr>
 * </table>
 *
 * <p>{@code assigneeActive}：负责人是否仍是项目的 ACTIVE 成员。
 * <strong>只在详情接口返回</strong>（列表接口不返回，避免 N+1——列表要批量调
 * {@code membersOf}）。{@code false} 时前端显示「负责人已不在项目内」。
 *
 * @param id                    任务标识
 * @param tenantId              租户标识
 * @param projectId             所属项目
 * @param code                  任务编码
 * @param title                 标题
 * @param description           描述，可为 {@code null}
 * @param taskType              任务类型
 * @param status                状态
 * @param priority              优先级 code，可为 {@code null}
 * @param parentId              父任务，可为 {@code null}
 * @param path                  物化路径
 * @param depth                 深度（0-based，根 = 0）
 * @param assigneeEmployeeId    负责人，可为 {@code null}
 * @param reporterEmployeeId    报告人，可为 {@code null}
 * @param cycleId               迭代标识，可为 {@code null}
 * @param dueDate               截止日期，可为 {@code null}
 * @param estimatedHours        预估工时，可为 {@code null}
 * @param actualHours           实际工时（派生）
 * @param completedAt           完成时间，可为 {@code null}
 * @param cancelledAt           取消时间，可为 {@code null}
 * @param cancelledReason       取消理由，可为 {@code null}
 * @param reopenedAt            重新打开时间，可为 {@code null}
 * @param reopenReason          重新打开理由，可为 {@code null}
 * @param verifiedAt            确认修复时间，可为 {@code null}
 * @param verifiedByEmployeeId  确认修复人，可为 {@code null}
 * @param version               乐观锁版本
 * @param createdAt             创建时间
 * @param createdBy             创建人账号标识，可为 {@code null}
 * @param updatedAt             更新时间
 * @param updatedBy             更新人账号标识，可为 {@code null}
 * @param allowedActions        允许的动作清单
 * @param governor              当前用户是否治理者
 * @param myRole                项目角色，可为 {@code null}
 * @param projectWritable       项目是否可写
 * @param assigneeActive        负责人是否仍是 ACTIVE 项目成员
 * @param labels                标签列表（解析不到的项 {@code deleted = true}）
 * @param requirements          关联需求列表
 * @param childCount            直接子任务数
 * @param commentCount          评论数（含软删除）
 * @param attachmentCount       附件数
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record TaskDetailView(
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
        List<TaskLabelView> labels,
        List<TaskRequirementView> requirements,
        int childCount,
        long commentCount,
        int attachmentCount,
        String severity,
        String resolution,
        String environment,
        String reproductionSteps,
        Integer storyPoints) {

    /** 兼容旧 40 参构造。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public TaskDetailView(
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
            List<TaskLabelView> labels,
            List<TaskRequirementView> requirements,
            int childCount,
            long commentCount,
            int attachmentCount) {
        this(id, tenantId, projectId, code, title, description, taskType, status, priority,
                parentId, path, depth, assigneeEmployeeId, reporterEmployeeId, cycleId, dueDate,
                estimatedHours, actualHours, completedAt, cancelledAt, cancelledReason, reopenedAt,
                reopenReason, verifiedAt, verifiedByEmployeeId, version, createdAt, createdBy,
                updatedAt, updatedBy, allowedActions, governor, myRole, projectWritable,
                assigneeActive, labels, requirements, childCount, commentCount, attachmentCount,
                null, null, null, null, null);
    }
}
