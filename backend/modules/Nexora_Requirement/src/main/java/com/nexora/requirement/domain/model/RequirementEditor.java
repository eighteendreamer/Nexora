package com.nexora.requirement.domain.model;

import java.time.LocalDate;
import java.util.Set;

/**
 * 需求基本信息的修改意图（{@code PATCH /api/v1/requirements/{id}} 的领域侧入参）。
 *
 * <p><strong>为什么需要「哪些字段被提供了」这一维度</strong>：{@code 04-api-contract.md}
 * §3.4 明确「<strong>未传的字段不修改</strong>（PATCH 语义）；<strong>传 {@code null}
 * 表示设为空</strong>（与『不传』不同）」。而 Java 的 {@code null} 无法同时表达这两件事——
 * 一个可空字段既可能是「没传」，也可能是「传了 null」。
 *
 * <p>因此本记录显式携带 {@link #presentFields()}：它列出请求里<strong>出现过的</strong>
 * 字段名（包括以 {@code null} 出现的）。聚合据此区分：
 *
 * <pre>
 * presentFields 含 "dueDate" 且 dueDate == null → 清空截止日期
 * presentFields 不含 "dueDate"                  → 不改动截止日期
 * </pre>
 *
 * <p><strong>为什么不用反射做新旧对象对比</strong>（决策 D35）：反射无法区分
 * 「未传」与「传了 null」，且会把自定义字段的值也 diff 出来（而那是被禁止的）。
 *
 * @param presentFields    请求里出现过的字段名集合（见本类的字段名常量）
 * @param title            新标题，可为 {@code null}
 * @param description      新正文，可为 {@code null}（传 {@code null} 表示清空）
 * @param priority         新优先级编码，可为 {@code null}
 * @param ownerEmployeeId  新负责人员工标识，可为 {@code null}
 * @param dueDate          新截止日期，可为 {@code null}
 * @param requirementType  新类型，可为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record RequirementEditor(
        Set<String> presentFields,
        String title,
        String description,
        String priority,
        Long ownerEmployeeId,
        LocalDate dueDate,
        RequirementType requirementType,
        Long projectId,
        String acceptanceCriteria,
        Integer storyPoints) {

    /** 字段名：标题。 */
    public static final String FIELD_TITLE = "title";

    /** 字段名：正文。 */
    public static final String FIELD_DESCRIPTION = "description";

    /** 字段名：优先级。 */
    public static final String FIELD_PRIORITY = "priority";

    /** 字段名：负责人。 */
    public static final String FIELD_OWNER_EMPLOYEE_ID = "ownerEmployeeId";

    /** 字段名：截止日期。 */
    public static final String FIELD_DUE_DATE = "dueDate";

    /** 字段名：需求类型。 */
    public static final String FIELD_REQUIREMENT_TYPE = "requirementType";

    /** 字段名：所属项目（仅允许为未关联项目的 DRAFT 草稿绑定）。 */
    public static final String FIELD_PROJECT_ID = "projectId";

    /** 字段名：验收标准。 */
    public static final String FIELD_ACCEPTANCE_CRITERIA = "acceptanceCriteria";

    /** 字段名：故事点。 */
    public static final String FIELD_STORY_POINTS = "storyPoints";

    public RequirementEditor {
        presentFields = presentFields == null ? Set.of() : Set.copyOf(presentFields);
    }

    /** 兼容不含 projectId 与扩展字段的旧构造。 */
    public RequirementEditor(
            Set<String> presentFields,
            String title,
            String description,
            String priority,
            Long ownerEmployeeId,
            LocalDate dueDate,
            RequirementType requirementType) {
        this(presentFields, title, description, priority, ownerEmployeeId, dueDate,
                requirementType, null, null, null);
    }

    /** 兼容含 projectId 的 8 参构造。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public RequirementEditor(
            Set<String> presentFields,
            String title,
            String description,
            String priority,
            Long ownerEmployeeId,
            LocalDate dueDate,
            RequirementType requirementType,
            Long projectId) {
        this(presentFields, title, description, priority, ownerEmployeeId, dueDate,
                requirementType, projectId, null, null);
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
