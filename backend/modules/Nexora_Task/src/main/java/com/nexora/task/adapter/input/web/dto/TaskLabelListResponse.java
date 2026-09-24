package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskLabelView;
import java.util.List;

/**
 * 标签列表响应。
 *
 * <p>对应 {@code 04-api-contract.md} §8.3。形状是 {@code { items, total }}。
 *
 * <p>数据来源是 M06 的 {@code ProjectQueryFacade.labelsOf} + 在内存里按
 * {@code labelId} 过滤（契约 §8.3）。解析不到的标签返回 {@code deleted: true}
 * 而不是丢弃（决策 D55）。
 *
 * <p><strong>标签没有独立的分页读用例</strong>：它的内容由详情读模型
 * （{@code TaskDetailView.labels()}）提供，因此本响应从读模型列表构造，
 * {@code total} 即列表长度。
 *
 * @param items 标签
 * @param total 标签数
 */
public record TaskLabelListResponse(List<TaskLabelResponse> items, long total) {

    /**
     * 由读模型列表转换。
     *
     * @param views 标签读模型
     * @return 响应
     */
    public static TaskLabelListResponse from(List<TaskLabelView> views) {
        return new TaskLabelListResponse(
                views.stream().map(TaskLabelResponse::from).toList(), views.size());
    }
}
