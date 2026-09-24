package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskCycleView;

/**
 * 迭代（周期）响应。
 *
 * <p>对应 {@code 04-api-contract.md} §5.4 的 {@code cycle} 字段。
 *
 * <p><strong>它不在 M08 的表里</strong>：M08 只存 {@code cycle_id}，迭代的名称、
 * 状态与起止日期来自 M06 的 {@code ProjectQueryFacade.cyclesOf}
 * （其 Javadoc 原文：「供 M08 的迭代看板」）。M06 不可用时该字段为 {@code null}
 * 并带 {@code degradations}。
 *
 * <p><strong>日期用字符串</strong>：与 M06 的快照一致（{@code "2026-09-15"}），
 * 不引入额外的时区约定。
 *
 * @param id        迭代标识
 * @param name      迭代名称
 * @param status    迭代状态
 * @param startDate 开始日期（ISO-8601 date）
 * @param endDate   结束日期（ISO-8601 date）
 */
public record TaskCycleResponse(
        long id, String name, String status, String startDate, String endDate) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应；入参为 {@code null} 时返回 {@code null}
     */
    public static TaskCycleResponse from(TaskCycleView view) {
        if (view == null) {
            return null;
        }
        return new TaskCycleResponse(
                view.id(), view.name(), view.status(), view.startDate(), view.endDate());
    }
}
