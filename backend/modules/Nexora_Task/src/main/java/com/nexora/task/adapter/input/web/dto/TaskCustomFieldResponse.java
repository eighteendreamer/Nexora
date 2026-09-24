package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskCustomFieldView;
import java.util.List;

/**
 * 自定义字段响应（定义 + 取值）。
 *
 * <p>对应 {@code 04-api-contract.md} §10.2。
 *
 * <p><strong>M08 只编排，不存值</strong>：定义与取值都来自 M04 的 Facade
 * （读走 {@code CustomFieldFacade}，写走 {@code CustomFieldWriteFacade}），
 * {@code entityType} 是 {@code "TASK"}。M08 没有自定义字段的表。
 *
 * <p><strong>定义与取值合并成一个对象</strong>：分开返回会让前端必须按
 * {@code fieldCode} 自己做一次 join，而「这个字段的取值是什么」是一个问题，
 * 不是一个可以拆开的问题。
 *
 * @param fieldCode 字段编码
 * @param name      字段展示名
 * @param fieldType 字段类型
 * @param value     字段取值，可为 {@code null}（未填）
 * @param options   可选值（{@code SELECT} 类字段才有），空数组表示无选项
 */
public record TaskCustomFieldResponse(
        String fieldCode,
        String name,
        String fieldType,
        String value,
        List<TaskCustomFieldOptionResponse> options) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TaskCustomFieldResponse from(TaskCustomFieldView view) {
        return new TaskCustomFieldResponse(
                view.fieldCode(),
                view.name(),
                view.fieldType(),
                view.value(),
                view.options().stream().map(TaskCustomFieldOptionResponse::from).toList());
    }
}
