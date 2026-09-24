package com.nexora.task.application.query;

import java.util.List;

/**
 * 关联 / 标签整体替换的响应读模型
 * （对应 {@code PUT /api/v1/tasks/{taskId}/requirements} 与 {@code /labels}）。
 *
 * <p>对应 {@code 04-api-contract.md} §8.2 与 §8.4。
 *
 * <p><strong>返回 {@code added} / {@code removed} 差集</strong>：前端要提示
 * 「已关联 1 条、已解除 1 条」，而前端自己算差集需要维护「原集合」的副本——
 * 那又是一个前端状态副本。<strong>后端算好，前端只渲染</strong>
 * （与 {@code allowedActions} 同一原则）。
 *
 * @param taskId  任务标识
 * @param version 替换后的乐观锁版本
 * @param ids     替换后的完整集合
 * @param added   本次新增的标识
 * @param removed 本次移除的标识
 */
public record TaskLinkReplaceView(
        long taskId,
        long version,
        List<Long> ids,
        List<Long> added,
        List<Long> removed) {
}
