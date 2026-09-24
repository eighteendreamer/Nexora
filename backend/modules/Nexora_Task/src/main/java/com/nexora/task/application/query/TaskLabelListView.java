package com.nexora.task.application.query;

import java.util.List;

/**
 * 标签列表读模型（对应 {@code GET /api/v1/tasks/{taskId}/labels}）。
 *
 * @param items 标签列表
 * @param total 标签数
 */
public record TaskLabelListView(List<TaskLabelView> items, long total) {
}
