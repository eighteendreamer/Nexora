package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskCustomFieldListView;
import java.util.List;

/**
 * 自定义字段列表响应。
 *
 * <p>对应 {@code 04-api-contract.md} §10.2。形状是 {@code { items, total }}。
 *
 * <p>M04 不可用时返回空列表 + 降级记录（契约 §1.7 的第 6 条）：
 * 「自定义字段不可用」不应该让整个详情页 500。
 *
 * @param items 自定义字段（定义 + 取值）
 * @param total 字段数
 */
public record TaskCustomFieldListResponse(List<TaskCustomFieldResponse> items, long total) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TaskCustomFieldListResponse from(TaskCustomFieldListView view) {
        return new TaskCustomFieldListResponse(
                view.items().stream().map(TaskCustomFieldResponse::from).toList(), view.total());
    }
}
