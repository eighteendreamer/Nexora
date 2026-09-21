package com.nexora.requirement.application.query;

import java.util.Map;

/**
 * 需求模板读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §10.1。
 *
 * <p><strong>{@code defaultCustomFields} 的键是字符串形式的字段标识</strong>：
 * JSON 的对象键只能是字符串，把它在应用层就转成 {@code Map<String, String>}
 * 可以让 Web 层与「写入时 {@code Map<String,String> → Map<Long,String>}」的转换
 * 保持同一处实现（{@code RequirementWebSupport}）。
 *
 * @param id                      模板标识
 * @param name                    模板名
 * @param description             模板说明，可为 {@code null}
 * @param projectId               项目标识，{@code null} 表示租户级
 * @param defaultType             默认类型，可为 {@code null}
 * @param defaultPriority         默认优先级编码，可为 {@code null}
 * @param defaultOwnerEmployeeId  默认负责人员工标识，可为 {@code null}
 * @param defaultDueOffsetDays    默认截止偏移天数，可为 {@code null}
 * @param defaultCustomFields     字段标识 → 默认取值
 * @param enabled                 是否启用
 * @param version                 乐观锁版本
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record RequirementTemplateView(
        Long id,
        String name,
        String description,
        Long projectId,
        String defaultType,
        String defaultPriority,
        Long defaultOwnerEmployeeId,
        Integer defaultDueOffsetDays,
        Map<String, String> defaultCustomFields,
        boolean enabled,
        long version) {
}
