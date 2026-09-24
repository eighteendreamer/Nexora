package com.nexora.task.application.query;

import java.util.List;

/**
 * 关联需求列表读模型（对应 {@code GET /api/v1/tasks/{taskId}/requirements}）。
 *
 * @param items 关联需求列表
 * @param total 关联数
 */
public record TaskRequirementListView(List<TaskRequirementView> items, long total) {
}
