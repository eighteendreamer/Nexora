package com.nexora.task.application.query;

import java.util.List;

/**
 * 子任务树读模型（对应 {@code GET /api/v1/projects/{projectId}/tasks/tree}）。
 *
 * <p>对应 {@code 04-api-contract.md} §5.3。树<strong>没有分页</strong>
 * ——树视图的语义是「一次看全」，但受 {@code maxDepth} 限制。
 * {@code total} 是树里的<strong>节点总数</strong>（不是根数）。
 *
 * @param items 根节点列表（按 {@code path ASC, id ASC} 前序）
 * @param total 节点总数
 */
public record TaskTreeView(List<TaskTreeNodeView> items, long total) {
}
