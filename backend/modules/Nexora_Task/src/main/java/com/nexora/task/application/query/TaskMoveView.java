package com.nexora.task.application.query;

/**
 * 移动任务响应读模型（对应 {@code PUT /api/v1/tasks/{taskId}/parent}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.7。{@code affectedCount} = 受影响的子树节点数
 * （含自身）。<strong>前端应提示</strong>「本次移动影响 N 个任务」——因为这是一个
 * <strong>批量操作</strong>。
 *
 * @param taskId        任务标识
 * @param parentId      移动后的父任务，{@code null} 表示根
 * @param path          移动后的物化路径
 * @param depth         移动后的深度
 * @param affectedCount 受影响的子树节点数（含自身）
 */
public record TaskMoveView(
        long taskId, Long parentId, String path, int depth, int affectedCount) {
}
