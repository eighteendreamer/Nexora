package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskTreeNodeView;
import java.util.List;

/**
 * 子任务树节点响应。
 *
 * <p>对应 {@code 04-api-contract.md} §5.3。
 *
 * <p><strong>{@code depth} 是 0-based</strong>（根 = 0）：树里也返回它，
 * 让前端不需要自己算层级（{@code 00-scope} §5 坑 #2 要求有断言）。
 *
 * <p><strong>{@code children} 是空数组而不是 {@code null}</strong>：叶子节点是
 * {@code []}，前端不需要判空（{@code null} 会让 {@code map} 报错）。
 * 该归一由读模型保证，本响应只是转发。
 *
 * @param id       任务标识
 * @param code     任务编码
 * @param title    标题
 * @param taskType 类型
 * @param status   状态
 * @param depth    深度（0-based）
 * @param children 子节点（空数组表示叶子）
 */
public record TaskTreeNodeResponse(
        long id,
        String code,
        String title,
        String taskType,
        String status,
        int depth,
        List<TaskTreeNodeResponse> children) {

    /**
     * 由读模型递归转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TaskTreeNodeResponse from(TaskTreeNodeView view) {
        return new TaskTreeNodeResponse(
                view.id(),
                view.code(),
                view.title(),
                view.taskType(),
                view.status(),
                view.depth(),
                view.children().stream().map(TaskTreeNodeResponse::from).toList());
    }
}
