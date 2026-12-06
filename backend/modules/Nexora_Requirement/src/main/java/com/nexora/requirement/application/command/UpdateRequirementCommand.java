package com.nexora.requirement.application.command;

import com.nexora.requirement.domain.model.RequirementEditor;
import com.nexora.requirement.domain.model.RequirementType;
import java.time.LocalDate;
import java.util.Set;

/**
 * 更新需求基本信息的命令（{@code PATCH} 语义）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.4。它<strong>必须</strong>携带
 * {@link #presentFields}——契约要求区分「未传」与「传 {@code null}」：
 *
 * <pre>
 * presentFields 含 "dueDate" 且 dueDate == null → 清空截止日期
 * presentFields 不含 "dueDate"                  → 不改动截止日期
 * </pre>
 *
 * <p><strong>为什么不让 Web 层用可空字段「猜」</strong>：Java 的 {@code null} 无法同时
 * 表达这两件事，而猜错的后果是<strong>静默清空用户数据</strong>——「打开详情页再保存」
 * 会把没碰过的字段全部清掉，且没有任何报错。因此 Web 层显式读取请求体里
 * <strong>出现过的键</strong>（{@code RequirementWebSupport.updateCommand}），
 * 而不是依赖反序列化的默认值。
 *
 * <p>字段名常量复用 {@link RequirementEditor} 的 {@code FIELD_*}：
 * 「哪些字段可改」这件事只有一处定义。
 *
 * <p><strong>{@code requirementType} 是原始字符串而不是枚举</strong>：
 * 「外部类型名 → 枚举」的转换只应在应用层发生一次（否则 Web 层与命令服务
 * 各解析一遍，非法值的错误码会在两处分叉）。
 *
 * @param presentFields   请求里出现过的字段名集合
 * @param title           新标题，可为 {@code null}
 * @param description     新正文，可为 {@code null}
 * @param priority        新优先级编码，可为 {@code null}
 * @param ownerEmployeeId 新负责人员工标识，可为 {@code null}
 * @param dueDate         新截止日期，可为 {@code null}
 * @param requirementType 新类型（原始名），可为 {@code null}
 * @param version         乐观锁版本（必填）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record UpdateRequirementCommand(
        Set<String> presentFields,
        String title,
        String description,
        String priority,
        Long ownerEmployeeId,
        LocalDate dueDate,
        String requirementType,
        Long version,
        Long projectId,
        String acceptanceCriteria,
        Integer storyPoints) {

    /**
     * 构造命令并归一 {@code presentFields}。
     */
    public UpdateRequirementCommand {
        presentFields = presentFields == null ? Set.of() : Set.copyOf(presentFields);
    }

    /** 兼容不含 projectId 与扩展字段的旧 8 参构造。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public UpdateRequirementCommand(
            Set<String> presentFields,
            String title,
            String description,
            String priority,
            Long ownerEmployeeId,
            LocalDate dueDate,
            String requirementType,
            Long version) {
        this(presentFields, title, description, priority, ownerEmployeeId, dueDate,
                requirementType, version, null, null, null);
    }

    /** 兼容 9 参构造。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public UpdateRequirementCommand(
            Set<String> presentFields,
            String title,
            String description,
            String priority,
            Long ownerEmployeeId,
            LocalDate dueDate,
            String requirementType,
            Long version,
            Long projectId) {
        this(presentFields, title, description, priority, ownerEmployeeId, dueDate,
                requirementType, version, projectId, null, null);
    }

    /**
     * 转为领域层的修改意图。
     *
     * @param parsedType 已解析的类型；{@code null} 表示「未传」或「传 null」
     * @return 修改意图
     */
    public RequirementEditor toEditor(RequirementType parsedType) {
        return new RequirementEditor(
                presentFields, title, description, priority, ownerEmployeeId, dueDate,
                parsedType, projectId, acceptanceCriteria, storyPoints);
    }
}
