package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.query.RequirementTemplateView;
import java.util.Map;

/**
 * 需求模板响应。
 *
 * <p>对应 {@code 04-api-contract.md} §10.1。
 *
 * <p>{@code projectId} 为 {@code null} 表示<strong>租户级</strong>模板；
 * 非空表示<strong>项目级</strong>模板（只对能看见该项目的人可见）。
 *
 * <p>{@code version} 在更新时必须回传——模板的并发保护与需求同源。
 *
 * @param id                    模板标识
 * @param name                  模板名
 * @param description           模板说明，可为 {@code null}
 * @param projectId             归属项目标识，{@code null} 表示租户级
 * @param defaultType           默认类型，可为 {@code null}
 * @param defaultPriority       默认优先级编码，可为 {@code null}
 * @param defaultOwnerEmployeeId 默认负责人员工标识，可为 {@code null}
 * @param defaultDueOffsetDays  默认截止日偏移，可为 {@code null}
 * @param defaultCustomFields   默认自定义字段（字段标识 → 值）
 * @param enabled               是否启用
 * @param version               乐观锁版本
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record RequirementTemplateResponse(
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

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static RequirementTemplateResponse from(RequirementTemplateView view) {
        return new RequirementTemplateResponse(
                view.id(),
                view.name(),
                view.description(),
                view.projectId(),
                view.defaultType(),
                view.defaultPriority(),
                view.defaultOwnerEmployeeId(),
                view.defaultDueOffsetDays(),
                view.defaultCustomFields(),
                view.enabled(),
                view.version());
    }
}
