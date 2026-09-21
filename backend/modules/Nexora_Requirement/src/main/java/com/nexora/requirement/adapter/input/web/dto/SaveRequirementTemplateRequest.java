package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.command.SaveRequirementTemplateCommand;
import com.nexora.requirement.domain.model.RequirementType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * 创建 / 更新需求模板请求。
 *
 * <p>对应 {@code 04-api-contract.md} §10.2。
 *
 * <p><strong>{@code projectId} 必须能区分「传 null」与「不传」</strong>（契约 §10.2）：
 * 创建时 {@code null} 表示租户级模板；更新时归属项目<strong>不可变更</strong>
 * （领域模型的 {@code update} 不接受 {@code projectId}），因此更新时提供不同的
 * {@code projectId} 会返回 400 而不是静默忽略。用显式的 {@code projectProvided}
 * 标志表达「是否提供了该字段」。
 *
 * <p><strong>{@code defaultType} 是字符串而不是枚举</strong>：与
 * {@link CreateRequirementRequest} 同一取舍——非法值应由本模块的错误码体系回答。
 *
 * <p><strong>{@code defaultCustomFields} 不在这里校验取值的类型合法性</strong>
 * （契约 §10.2）：字段定义会变，创建需求时才校验。这里只做「键是数字」的解析。
 *
 * @param name                   模板名（1–128），必填
 * @param description            模板说明（≤ 2000），可为 {@code null}
 * @param projectId              归属项目标识，可为 {@code null}（租户级模板）
 * @param projectProvided        是否显式提供了归属项目
 * @param defaultType            默认类型，可为 {@code null}
 * @param defaultPriority        默认优先级编码，可为 {@code null}
 * @param defaultOwnerEmployeeId 默认负责人员工标识，可为 {@code null}
 * @param defaultDueOffsetDays   默认截止日偏移（0–365），可为 {@code null}
 * @param defaultCustomFields    默认自定义字段（字段标识 → 值），可为 {@code null}
 * @param enabled                是否启用，可为 {@code null}（不修改；创建时恒为启用）
 * @param version                乐观锁版本，更新时必填
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record SaveRequirementTemplateRequest(
        @NotBlank(message = "模板名不能为空")
        @Size(max = 128, message = "模板名不能超过 128 个字符")
        String name,
        @Size(max = 2000, message = "模板说明不能超过 2000 个字符")
        String description,
        Long projectId,
        Boolean projectProvided,
        String defaultType,
        String defaultPriority,
        Long defaultOwnerEmployeeId,
        Integer defaultDueOffsetDays,
        Map<String, String> defaultCustomFields,
        Boolean enabled,
        Long version) {

    /**
     * 转成应用层命令。
     *
     * @param parsedType      已解析的默认类型（{@code null} 表示未提供）
     * @param customFieldValues 已解析的默认自定义字段
     * @return 保存命令
     */
    public SaveRequirementTemplateCommand toCommand(
            RequirementType parsedType, Map<Long, String> customFieldValues) {
        return new SaveRequirementTemplateCommand(
                name,
                description,
                Boolean.TRUE.equals(projectProvided),
                projectId,
                parsedType,
                defaultPriority,
                defaultOwnerEmployeeId,
                defaultDueOffsetDays,
                customFieldValues,
                enabled,
                version);
    }
}
