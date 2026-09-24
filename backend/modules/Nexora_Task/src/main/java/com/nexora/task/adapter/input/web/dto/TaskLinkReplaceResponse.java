package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskLinkReplaceView;
import java.util.List;

/**
 * 关联 / 标签整体替换响应。
 *
 * <p>对应 {@code 04-api-contract.md} §8.2 与 §8.4。
 *
 * <p><strong>返回 {@code added} / {@code removed} 差集</strong>（决策 D54）：
 * 前端要提示「已关联 1 条、已解除 1 条」，而前端自己算差集需要维护「原集合」的副本
 * ——那又是一个前端状态副本。<strong>后端算好，前端只渲染</strong>
 * （与 {@code allowedActions} 同一原则）。
 *
 * <p><strong>{@code ids} 是替换后的完整集合</strong>：前端用它更新本地列表，
 * 不需要自己把 {@code added} 与 {@code removed} 合并回原集合。
 *
 * @param taskId  任务标识
 * @param version 替换后的乐观锁版本
 * @param ids     替换后的完整标识集合
 * @param added   本次新增的标识
 * @param removed 本次移除的标识
 */
public record TaskLinkReplaceResponse(
        long taskId, long version, List<Long> ids, List<Long> added, List<Long> removed) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TaskLinkReplaceResponse from(TaskLinkReplaceView view) {
        return new TaskLinkReplaceResponse(
                view.taskId(), view.version(), view.ids(), view.added(), view.removed());
    }
}
