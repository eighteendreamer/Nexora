package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.application.command.UpdateRequirementCommand;
import com.nexora.requirement.domain.model.RequirementEditor;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 更新需求基本信息请求（{@code PATCH} 语义）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.4。
 *
 * <p><strong>「不传」与「传 null」必须能区分</strong>（契约 §3.4）：前者表示
 * 「不修改」，后者表示「设为空」。纯 Java 的 {@code null} 字段<strong>无法</strong>
 * 表达这个区别（Jackson 在两种情况下给出的都是 {@code null}）。
 * 契约给的实现方向是「用独立的 DTO，字段名带 override 语义，而不是用
 * {@code Optional} 包装」（§3.1 / §3.4），因此本请求用<strong>显式的
 * {@code clearXxx} 标志</strong>表达「设为空」：
 *
 * <table border="1">
 *   <caption>三种输入的语义</caption>
 *   <tr><th>输入</th><th>含义</th></tr>
 *   <tr><td>字段不出现</td><td>不修改</td></tr>
 *   <tr><td>字段出现且非 {@code null}</td><td>改成该值</td></tr>
 *   <tr><td>{@code "clearPriority": true}</td><td>把该字段<strong>置空</strong></td></tr>
 * </table>
 *
 * <p>「同时传值与 {@code clear} 标志」返回 400：两者矛盾时静默取其中之一会让
 * 「我明明传了值」与「结果为空」同时成立，而这类问题只会被用户当成 Bug 报上来。
 *
 * <p><strong>{@code version} 必填</strong>：缺失返回 400，<strong>不是</strong>
 * 「跳过检查」——那会让并发保护形同虚设。
 *
 * @param title           新标题（1–256），可为 {@code null}（不修改）
 * @param description     新正文（≤ 20000），可为 {@code null}（不修改）
 * @param clearDescription 是否清空正文
 * @param priority        新优先级编码，可为 {@code null}（不修改）
 * @param clearPriority   是否清空优先级
 * @param ownerEmployeeId 新负责人员工标识，可为 {@code null}（不修改）
 * @param clearOwner      是否清空负责人
 * @param dueDate         新截止日期，可为 {@code null}（不修改）
 * @param clearDueDate    是否清空截止日期
 * @param requirementType 新类型（{@code EPIC} / {@code STORY} / {@code SUBTASK}），可为 {@code null}（不修改）
 * @param version         乐观锁版本，必填
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record UpdateRequirementRequest(
        @Size(max = 256, message = "需求标题不能超过 256 个字符")
        String title,
        @Size(max = 20000, message = "需求正文不能超过 20000 个字符")
        String description,
        Boolean clearDescription,
        String priority,
        Boolean clearPriority,
        Long ownerEmployeeId,
        Boolean clearOwner,
        LocalDate dueDate,
        Boolean clearDueDate,
        String requirementType,
        @NotNull(message = "更新需求必须提供 version（乐观锁）")
        Long version,
        Long projectId,
        @Size(max = 10000, message = "验收标准不能超过 10000 个字符")
        String acceptanceCriteria,
        Boolean clearAcceptanceCriteria,
        Integer storyPoints,
        Boolean clearStoryPoints) {

    /** 兼容不含 projectId 与扩展字段的旧 11 参构造。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public UpdateRequirementRequest(
            String title,
            String description,
            Boolean clearDescription,
            String priority,
            Boolean clearPriority,
            Long ownerEmployeeId,
            Boolean clearOwner,
            LocalDate dueDate,
            Boolean clearDueDate,
            String requirementType,
            Long version) {
        this(title, description, clearDescription, priority, clearPriority, ownerEmployeeId,
                clearOwner, dueDate, clearDueDate, requirementType, version, null,
                null, null, null, null);
    }

    /** 兼容 12 参构造。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public UpdateRequirementRequest(
            String title,
            String description,
            Boolean clearDescription,
            String priority,
            Boolean clearPriority,
            Long ownerEmployeeId,
            Boolean clearOwner,
            LocalDate dueDate,
            Boolean clearDueDate,
            String requirementType,
            Long version,
            Long projectId) {
        this(title, description, clearDescription, priority, clearPriority, ownerEmployeeId,
                clearOwner, dueDate, clearDueDate, requirementType, version, projectId,
                null, null, null, null);
    }

    /**
     * 转成应用层命令（含「哪些字段被显式提供」的集合）。
     *
     * @return 更新命令
     */
    public UpdateRequirementCommand toCommand() {
        Set<String> presentFields = new LinkedHashSet<>();
        add(presentFields, RequirementEditor.FIELD_TITLE, title != null);
        add(presentFields, RequirementEditor.FIELD_DESCRIPTION,
                description != null || cleared(clearDescription));
        add(presentFields, RequirementEditor.FIELD_PRIORITY,
                priority != null || cleared(clearPriority));
        add(presentFields, RequirementEditor.FIELD_OWNER_EMPLOYEE_ID,
                ownerEmployeeId != null || cleared(clearOwner));
        add(presentFields, RequirementEditor.FIELD_DUE_DATE,
                dueDate != null || cleared(clearDueDate));
        add(presentFields, RequirementEditor.FIELD_REQUIREMENT_TYPE, requirementType != null);
        add(presentFields, RequirementEditor.FIELD_PROJECT_ID, projectId != null);
        add(presentFields, RequirementEditor.FIELD_ACCEPTANCE_CRITERIA,
                acceptanceCriteria != null || cleared(clearAcceptanceCriteria));
        add(presentFields, RequirementEditor.FIELD_STORY_POINTS,
                storyPoints != null || cleared(clearStoryPoints));
        return new UpdateRequirementCommand(
                presentFields,
                title,
                cleared(clearDescription) ? null : description,
                cleared(clearPriority) ? null : priority,
                cleared(clearOwner) ? null : ownerEmployeeId,
                cleared(clearDueDate) ? null : dueDate,
                requirementType,
                version,
                projectId,
                cleared(clearAcceptanceCriteria) ? null : acceptanceCriteria,
                cleared(clearStoryPoints) ? null : storyPoints);
    }

    /**
     * 校验「值与 clear 标志同时出现」的矛盾输入。
     *
     * <p>它在控制器里、命令构造<strong>之前</strong>调用：矛盾输入必须在任何
     * 数据库交互之前被拒绝，否则用户会看到一个来自后续步骤的、与真正原因无关的错误。
     *
     * @throws NexoraException 值与 clear 标志同时提供（400）
     */
    public void validateExclusive() {
        requireExclusive(description, clearDescription, "description");
        requireExclusive(priority, clearPriority, "priority");
        requireExclusive(ownerEmployeeId, clearOwner, "ownerEmployeeId");
        requireExclusive(dueDate, clearDueDate, "dueDate");
        requireExclusive(acceptanceCriteria, clearAcceptanceCriteria, "acceptanceCriteria");
        requireExclusive(storyPoints, clearStoryPoints, "storyPoints");
    }

    /**
     * 判断 clear 标志是否为真。
     *
     * @param flag 标志，可为 {@code null}
     * @return 为 {@code TRUE} 时返回 {@code true}
     */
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

    /**
     * 断言值与 clear 标志不同时出现。
     *
     * @param value 值，可为 {@code null}
     * @param flag  clear 标志，可为 {@code null}
     * @param field 字段名（用于错误信息）
     * @throws NexoraException 两者同时提供
     */
    private static void requireExclusive(Object value, Boolean flag, String field) {
        if (value != null && cleared(flag)) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "字段 " + field + " 不能同时提供新值与 clear 标志");
        }
    }
}
