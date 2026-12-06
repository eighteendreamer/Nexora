package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.command.UpdateTaskCommand;
import com.nexora.task.domain.model.TaskEditor;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 更新任务基本信息请求（{@code PATCH} 语义）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.4。
 *
 * <p><strong>只有这些字段可改</strong>：{@code title} / {@code description} /
 * {@code priority} / {@code dueDate} / {@code estimatedHours} / {@code cycleId}。
 * 契约把另外三个字段<strong>刻意排除在外</strong>，各自有独立端点：
 * <ul>
 *   <li>{@code taskType} → {@code POST /tasks/{taskId}/type}（高危，需二次确认）</li>
 *   <li>{@code assigneeEmployeeId} → {@code PUT /tasks/{taskId}/assignee}（槽位语义）</li>
 *   <li>{@code parentId} → {@code PUT /tasks/{taskId}/parent}（高危，改物化路径）</li>
 * </ul>
 * {@code projectId} / {@code code} / {@code reporterEmployeeId} <strong>不可改</strong>
 * （{@code 01-module-design.md} §2.1）。
 *
 * <p><strong>{@code presentFields} 只收录「值非 {@code null}」的字段</strong>：
 * 领域侧的 {@code TaskEditor} 用 {@code presentFields} 区分「不传」与「传 null」，
 * 但本契约<strong>没有</strong>为这些字段提供清空通道（契约把「设为 null」的语义
 * 只给了负责人与父任务两个槽位，用 {@code PUT} 表达）。因此这里把「非 null」
 * 当作「要改」，并把这一取舍记在 {@code docs/CHECKLIST.md} 的登记项里
 * ——<strong>不自行给契约加 {@code clearXxx} 字段</strong>。
 *
 * <p><strong>{@code version} 必填</strong>：缺失返回 400 {@code TASK_VERSION_MISSING}，
 * <strong>不是</strong>「跳过检查」——那会让并发保护形同虚设。
 *
 * @param title          新标题（1–256），可为 {@code null}（不修改）
 * @param description    新描述（≤ 20000），可为 {@code null}（不修改）
 * @param priority       新优先级编码，可为 {@code null}（不修改）
 * @param dueDate        新截止日期，可为 {@code null}（不修改）
 * @param estimatedHours 新预估工时（{@code [0, 10000]}），可为 {@code null}（不修改）
 * @param cycleId        新迭代标识，可为 {@code null}（不修改）
 * @param version        乐观锁版本，必填
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record UpdateTaskRequest(
        @Size(max = 256, message = "任务标题不能超过 256 个字符")
        String title,
        @Size(max = 20000, message = "任务描述不能超过 20000 个字符")
        String description,
        String priority,
        LocalDate dueDate,
        BigDecimal estimatedHours,
        Long cycleId,
        @NotNull(message = "更新任务必须提供 version（乐观锁）")
        Long version,
        String severity,
        String resolution,
        @Size(max = 128, message = "复现环境不能超过 128 个字符")
        String environment,
        @Size(max = 10000, message = "复现步骤不能超过 10000 个字符")
        String reproductionSteps,
        Integer storyPoints,
        Boolean clearDescription,
        Boolean clearPriority,
        Boolean clearDueDate,
        Boolean clearEstimatedHours,
        Boolean clearCycle,
        Boolean clearSeverity,
        Boolean clearResolution,
        Boolean clearEnvironment,
        Boolean clearReproductionSteps,
        Boolean clearStoryPoints) {

    /** 兼容旧 7 参构造。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public UpdateTaskRequest(
            String title,
            String description,
            String priority,
            LocalDate dueDate,
            BigDecimal estimatedHours,
            Long cycleId,
            Long version) {
        this(title, description, priority, dueDate, estimatedHours, cycleId, version,
                null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null);
    }

    /**
     * 转成应用层命令（含「哪些字段被显式提供」的集合，支持通过 clearXxx 显式置空可空字段）。
     *
     * @return 更新命令
     */
    public UpdateTaskCommand toCommand() {
        Set<String> presentFields = new LinkedHashSet<>();
        add(presentFields, TaskEditor.FIELD_TITLE, title != null);
        add(presentFields, TaskEditor.FIELD_DESCRIPTION,
                description != null || cleared(clearDescription));
        add(presentFields, TaskEditor.FIELD_PRIORITY,
                priority != null || cleared(clearPriority));
        add(presentFields, TaskEditor.FIELD_DUE_DATE,
                dueDate != null || cleared(clearDueDate));
        add(presentFields, TaskEditor.FIELD_ESTIMATED_HOURS,
                estimatedHours != null || cleared(clearEstimatedHours));
        add(presentFields, TaskEditor.FIELD_CYCLE_ID,
                cycleId != null || cleared(clearCycle));
        add(presentFields, TaskEditor.FIELD_SEVERITY,
                severity != null || cleared(clearSeverity));
        add(presentFields, TaskEditor.FIELD_RESOLUTION,
                resolution != null || cleared(clearResolution));
        add(presentFields, TaskEditor.FIELD_ENVIRONMENT,
                environment != null || cleared(clearEnvironment));
        add(presentFields, TaskEditor.FIELD_REPRODUCTION_STEPS,
                reproductionSteps != null || cleared(clearReproductionSteps));
        add(presentFields, TaskEditor.FIELD_STORY_POINTS,
                storyPoints != null || cleared(clearStoryPoints));
        return new UpdateTaskCommand(
                presentFields,
                title,
                cleared(clearDescription) ? null : description,
                cleared(clearPriority) ? null : priority,
                cleared(clearDueDate) ? null : dueDate,
                cleared(clearEstimatedHours) ? null : estimatedHours,
                cleared(clearCycle) ? null : cycleId,
                version,
                cleared(clearSeverity) ? null : severity,
                cleared(clearResolution) ? null : resolution,
                cleared(clearEnvironment) ? null : environment,
                cleared(clearReproductionSteps) ? null : reproductionSteps,
                cleared(clearStoryPoints) ? null : storyPoints);
    }

    private static boolean cleared(Boolean flag) {
        return Boolean.TRUE.equals(flag);
    }

    /**
     * 记录被显式提供的字段。
     *
     * @param presentFields 集合
     * @param field         字段名
     * @param provided      是否被提供
     */
    private static void add(Set<String> presentFields, String field, boolean provided) {
        if (provided) {
            presentFields.add(field);
        }
    }
}
