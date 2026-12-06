package com.nexora.task.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

/**
 * 任务基本信息的修改意图（{@code PATCH /api/v1/tasks/{id}} 的领域侧入参）。
 *
 * <p><strong>为什么需要「哪些字段被提供了」这一维度</strong>：契约明确
 * 「<strong>未传的字段不修改</strong>（PATCH 语义）；<strong>传 {@code null}
 * 表示设为空</strong>（与『不传』不同）」。而 Java 的 {@code null} 无法同时表达
 * 这两件事——一个可空字段既可能是「没传」，也可能是「传了 null」。
 *
 * <p>因此本记录显式携带 {@link #presentFields()}：它列出请求里<strong>出现过的</strong>
 * 字段名（包括以 {@code null} 出现的）。聚合据此区分：
 *
 * <pre>
 * presentFields 含 "dueDate" 且 dueDate == null → 清空截止日期
 * presentFields 不含 "dueDate"                  → 不改动截止日期
 * </pre>
 *
 * <p><strong>为什么不用反射做新旧对象对比</strong>：反射无法区分
 * 「未传」与「传了 null」，且会把自定义字段的值也 diff 出来（而那是被禁止的）。
 *
 * <p><strong>哪些字段不在这里</strong>：
 * <ul>
 *   <li>{@code projectId}：<strong>不可变</strong>（换项目会让层级、标签、迭代、
 *       可见性全部失效，{@code 02-domain-model.md} §2.1）</li>
 *   <li>{@code reporterEmployeeId}：<strong>不可变</strong>（「谁报的」是历史事实）</li>
 *   <li>{@code parentId} / {@code path} / {@code depth}：走移动接口（层级校验不同）</li>
 *   <li>{@code status}：走状态机接口</li>
 *   <li>{@code code} / {@code id}：不可变</li>
 * </ul>
 *
 * @param presentFields       请求里出现过的字段名集合（见本类的字段名常量）
 * @param title               新标题，可为 {@code null}
 * @param description         新描述，可为 {@code null}（传 {@code null} 表示清空）
 * @param priority            新优先级编码，可为 {@code null}
 * @param taskType            新类型，可为 {@code null}（<strong>仅 {@code TODO} 时可改</strong>）
 * @param assigneeEmployeeId  新负责人员工标识，可为 {@code null}
 * @param cycleId             新迭代标识，可为 {@code null}
 * @param dueDate             新截止日期，可为 {@code null}
 * @param estimatedHours      新预估工时，可为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record TaskEditor(
        Set<String> presentFields,
        String title,
        String description,
        String priority,
        TaskType taskType,
        Long assigneeEmployeeId,
        Long cycleId,
        LocalDate dueDate,
        BigDecimal estimatedHours,
        String severity,
        String resolution,
        String environment,
        String reproductionSteps,
        Integer storyPoints) {

    /** 字段名：标题。 */
    public static final String FIELD_TITLE = "title";

    /** 字段名：描述。 */
    public static final String FIELD_DESCRIPTION = "description";

    /** 字段名：优先级。 */
    public static final String FIELD_PRIORITY = "priority";

    /** 字段名：任务类型。 */
    public static final String FIELD_TASK_TYPE = "taskType";

    /** 字段名：负责人。 */
    public static final String FIELD_ASSIGNEE_EMPLOYEE_ID = "assigneeEmployeeId";

    /** 字段名：迭代。 */
    public static final String FIELD_CYCLE_ID = "cycleId";

    /** 字段名：截止日期。 */
    public static final String FIELD_DUE_DATE = "dueDate";

    /** 字段名：预估工时。 */
    public static final String FIELD_ESTIMATED_HOURS = "estimatedHours";

    /** 字段名：缺陷严重程度。 */
    public static final String FIELD_SEVERITY = "severity";

    /** 字段名：解决结论。 */
    public static final String FIELD_RESOLUTION = "resolution";

    /** 字段名：复现环境。 */
    public static final String FIELD_ENVIRONMENT = "environment";

    /** 字段名：复现步骤。 */
    public static final String FIELD_REPRODUCTION_STEPS = "reproductionSteps";

    /** 字段名：故事点。 */
    public static final String FIELD_STORY_POINTS = "storyPoints";

    public TaskEditor {
        presentFields = presentFields == null ? Set.of() : Set.copyOf(presentFields);
    }

    /** 兼容旧 9 参构造。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public TaskEditor(
            Set<String> presentFields,
            String title,
            String description,
            String priority,
            TaskType taskType,
            Long assigneeEmployeeId,
            Long cycleId,
            LocalDate dueDate,
            BigDecimal estimatedHours) {
        this(presentFields, title, description, priority, taskType, assigneeEmployeeId,
                cycleId, dueDate, estimatedHours, null, null, null, null, null);
    }

    /**
     * 该字段是否出现在请求里（<strong>注意：出现不代表值非空</strong>）。
     *
     * @param fieldName 字段名
     * @return 出现返回 {@code true}
     */
    public boolean isPresent(String fieldName) {
        return presentFields.contains(fieldName);
    }
}
