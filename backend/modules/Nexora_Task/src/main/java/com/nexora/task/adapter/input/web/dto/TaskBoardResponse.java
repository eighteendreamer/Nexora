package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskBoardView;
import java.util.List;

/**
 * 看板视图响应。
 *
 * <p>对应 {@code 04-api-contract.md} §5.4。
 *
 * <p><strong>返回扁平列表，列由前端按 {@code status} 分组</strong>（决策 D52）：
 * 后端不做「列」——那会引入「看板配置」这个新概念（列有哪些、顺序、WIP 上限），
 * 而 {@code 00-scope} §18 没有它。
 *
 * <p><strong>{@code cycle} 字段来自 M06</strong>：M08 只存 {@code cycle_id}，
 * 迭代的名称与起止日期由 {@code ProjectQueryFacade.cyclesOf} 提供
 * （契约 §5.4）。未按迭代筛选或 M06 不可用时为 {@code null}。
 *
 * <p>列表项形状与任务列表完全一致（同一个读模型），因此这里直接复用
 * {@link TaskSummaryResponse}。
 *
 * @param items      看板卡片（扁平列表）
 * @param total      卡片总数
 * @param pageNumber 页码
 * @param pageSize   每页条数
 * @param cycle      当前迭代信息，可为 {@code null}
 */
public record TaskBoardResponse(
        List<TaskSummaryResponse> items,
        long total,
        int pageNumber,
        int pageSize,
        TaskCycleResponse cycle) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TaskBoardResponse from(TaskBoardView view) {
        return new TaskBoardResponse(
                view.items().stream().map(TaskSummaryResponse::from).toList(),
                view.total(),
                view.pageNumber(),
                view.pageSize(),
                TaskCycleResponse.from(view.cycle()));
    }
}
