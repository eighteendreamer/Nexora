package com.nexora.task.application.query;

import java.util.List;

/**
 * 子任务树节点读模型（对应 {@code GET /api/v1/projects/{projectId}/tasks/tree}）。
 *
 * <p>对应 {@code 04-api-contract.md} §5.3。<strong>{@code depth} 是 0-based</strong>
 * （根 = 0），树里也返回它，让前端不需要自己算层级。
 * 叶子节点的 {@code children} 是空列表（<strong>不是 {@code null}</strong>）。
 *
 * @param id       任务标识
 * @param code     任务编码
 * @param title    标题
 * @param taskType 任务类型
 * @param status   状态
 * @param depth    深度（0-based，根 = 0）
 * @param children 子节点（叶子为空列表）
 */
public record TaskTreeNodeView(
        long id,
        String code,
        String title,
        String taskType,
        String status,
        int depth,
        List<TaskTreeNodeView> children) {
}
