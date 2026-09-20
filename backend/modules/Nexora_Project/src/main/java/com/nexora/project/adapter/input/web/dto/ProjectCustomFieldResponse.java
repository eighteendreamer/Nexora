package com.nexora.project.adapter.input.web.dto;

import com.nexora.project.application.query.ProjectCustomFieldView;

/**
 * 项目级自定义字段响应（定义 + 取值合并）。
 *
 * <p>对应 {@code 04-api-contract.md} §2.3 与 §7.1。
 *
 * <p><strong>只返回启用中的字段定义</strong>（§2.3）：停用的定义不再展示，
 * 但历史取值不删——停用是「不再让用户填」，不是「抹掉已经填过的数据」。
 *
 * <p>{@code value} 一律是<strong>字符串</strong>：自定义字段的类型由 M04 的定义决定
 * （{@code decimal} / {@code date} / {@code multi_select}…），
 * 在 M06 里把它们解析成各自的 Java 类型会让「字段类型新增一种」变成 M06 的改动。
 * 调用方按 {@code fieldType} 自行解释。
 *
 * @param fieldId   字段定义标识
 * @param code      字段编码
 * @param label     字段展示名
 * @param fieldType 字段类型
 * @param value     字段取值，未填写时为 {@code null}
 * @param required  是否必填
 * @param enabled   是否启用
 * @param sortOrder 排序序号
 */
public record ProjectCustomFieldResponse(
        long fieldId,
        String code,
        String label,
        String fieldType,
        String value,
        boolean required,
        boolean enabled,
        int sortOrder) {

    /**
     * 由读模型构造响应。
     *
     * @param view 自定义字段读模型
     * @return 响应
     */
    public static ProjectCustomFieldResponse from(ProjectCustomFieldView view) {
        return new ProjectCustomFieldResponse(
                view.fieldId(),
                view.code(),
                view.label(),
                view.fieldType(),
                view.value(),
                view.required(),
                view.enabled(),
                view.sortOrder());
    }
}
