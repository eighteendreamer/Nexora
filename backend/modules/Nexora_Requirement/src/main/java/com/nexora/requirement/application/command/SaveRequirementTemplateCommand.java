package com.nexora.requirement.application.command;

import com.nexora.requirement.domain.model.RequirementType;
import java.util.Map;

/**
 * 保存需求模板的命令（创建与更新共用）。
 *
 * <p>对应 {@code 04-api-contract.md} §10.2。
 *
 * <p><strong>更新时的「{@code projectId} 传 {@code null} 表示设为租户级」</strong>：
 * 与 {@code PATCH} 需求一样，这里也需要区分「未传」与「传 {@code null}」。
 * {@link #projectProvided} 显式携带该维度，{@code false} 时保留模板原有的作用域
 * ——否则一次「改个模板名」会把项目级模板静默提升为租户级，
 * 让<strong>所有项目</strong>都看到它。
 *
 * <p><strong>{@code defaultCustomFields} 不在这里校验取值的类型合法性</strong>
 * （{@code 03-database-design.md} §5.3）：字段定义会变，模板只存「当时的默认值」，
 * 真正校验发生在<strong>从模板创建需求</strong>时。
 *
 * @param name                    模板名（必填）
 * @param description             模板说明，可为 {@code null}
 * @param projectProvided         请求里是否出现了 {@code projectId} 键
 * @param projectId               项目标识，{@code null} 表示租户级
 * @param defaultType             默认类型，可为 {@code null}
 * @param defaultPriority         默认优先级编码，可为 {@code null}
 * @param defaultOwnerEmployeeId  默认负责人员工标识，可为 {@code null}
 * @param defaultDueOffsetDays    默认截止偏移天数（0–365），可为 {@code null}
 * @param defaultCustomFields     字段标识 → 默认取值，可为 {@code null}
 * @param enabled                 是否启用；{@code null} 表示不改动（更新时）
 * @param version                 乐观锁版本（更新时必填）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record SaveRequirementTemplateCommand(
        String name,
        String description,
        boolean projectProvided,
        Long projectId,
        RequirementType defaultType,
        String defaultPriority,
        Long defaultOwnerEmployeeId,
        Integer defaultDueOffsetDays,
        Map<Long, String> defaultCustomFields,
        Boolean enabled,
        Long version) {
}
