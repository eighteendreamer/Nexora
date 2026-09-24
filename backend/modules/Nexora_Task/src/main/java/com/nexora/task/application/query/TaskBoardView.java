package com.nexora.task.application.query;

import java.util.List;

/**
 * 看板读模型（对应 {@code GET /api/v1/projects/{projectId}/tasks/board}）。
 *
 * <p>对应 {@code 04-api-contract.md} §5.4。<strong>看板返回扁平列表</strong>，
 * 列由前端按 {@code status} 分组——<strong>不做「后端算列」</strong>：
 * 那会引入「看板配置」这个新概念（列有哪些、顺序、WIP 上限），而 §18 没有它。
 *
 * @param items      任务列表项（同列表项形状）
 * @param total      总数
 * @param pageNumber 页码
 * @param pageSize   每页条数
 * @param cycle      迭代信息；未按迭代筛选时为 {@code null}
 */
public record TaskBoardView(
        List<TaskSummaryView> items,
        long total,
        int pageNumber,
        int pageSize,
        TaskCycleView cycle) {
}
