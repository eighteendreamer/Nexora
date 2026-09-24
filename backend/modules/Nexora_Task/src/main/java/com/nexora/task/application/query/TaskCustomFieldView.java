package com.nexora.task.application.query;

import java.util.List;

/**
 * 任务自定义字段读模型
 * （对应 {@code GET /api/v1/tasks/{taskId}/custom-fields}）。
 *
 * <p>对应 {@code 04-api-contract.md} §10.2。M08 <strong>只编排，不存值</strong>：
 * 定义与取值都来自 M04 的 {@code CustomFieldFacade}。
 *
 * @param fieldCode 字段编码
 * @param name      字段名称
 * @param fieldType 字段类型（M04 的 {@code fieldType}，小写外部名）
 * @param value     取值，可为 {@code null}
 * @param options   选项列表（解析自 M04 的 {@code options} JSON 文本；无选项时为空列表）
 */
public record TaskCustomFieldView(
        String fieldCode,
        String name,
        String fieldType,
        String value,
        List<TaskCustomFieldOptionView> options) {
}
