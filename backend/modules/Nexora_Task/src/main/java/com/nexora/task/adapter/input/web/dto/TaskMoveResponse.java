package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskMoveView;

/**
 * 移动任务响应。
 *
 * <p>对应 {@code 04-api-contract.md} §3.7。
 *
 * <p><strong>{@code affectedCount} 必须回传</strong>：它是「受影响的子树节点数
 * （含自身）」，前端据此提示「本次移动影响 3 个任务」——<strong>让批量副作用可见</strong>。
 * 不回传它，用户只会看到「移动成功」而库里已有若干行的 {@code path} 被改了。
 *
 * @param taskId        任务标识
 * @param parentId      移动后的父任务标识，可为 {@code null}（已移到根）
 * @param path          移动后的物化路径
 * @param depth         移动后的深度（0-based）
 * @param affectedCount 受影响的子树节点数（含自身）
 */
public record TaskMoveResponse(
        long taskId, Long parentId, String path, int depth, int affectedCount) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TaskMoveResponse from(TaskMoveView view) {
        return new TaskMoveResponse(
                view.taskId(), view.parentId(), view.path(), view.depth(), view.affectedCount());
    }
}
