package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskLabelView;

/**
 * 任务标签响应。
 *
 * <p>对应 {@code 04-api-contract.md} §8.3。
 *
 * <p><strong>解析不到的标签返回 {@code deleted: true} 而不是丢弃</strong>
 * （决策 D55）：M06 已删除的标签在任务上仍留有标识，静默丢弃会让
 * 「任务上挂着 3 个标签」变成「显示 2 个」，而用户无法知道为什么。
 * {@code deleted: true} 让前端显示「标签已删除」。
 *
 * <p>该归一由读模型保证（{@code TaskLabelView.deleted(labelId)}），本响应只是转发。
 *
 * @param id      标签标识
 * @param code    标签编码，已删除时为 {@code null}
 * @param name    标签名称，已删除时为 {@code null}
 * @param color   标签颜色，已删除时为 {@code null}
 * @param deleted 是否已删除
 */
public record TaskLabelResponse(long id, String code, String name, String color, boolean deleted) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TaskLabelResponse from(TaskLabelView view) {
        return new TaskLabelResponse(
                view.id(), view.code(), view.name(), view.color(), view.deleted());
    }
}
