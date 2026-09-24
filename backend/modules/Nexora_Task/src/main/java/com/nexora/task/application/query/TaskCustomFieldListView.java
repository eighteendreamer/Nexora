package com.nexora.task.application.query;

import java.util.List;

/**
 * 任务自定义字段列表读模型
 * （对应 {@code GET /api/v1/tasks/{taskId}/custom-fields}）。
 *
 * @param items 字段列表
 * @param total 字段数
 */
public record TaskCustomFieldListView(List<TaskCustomFieldView> items, long total) {
}
