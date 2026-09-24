package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskWorkLogListView;
import java.math.BigDecimal;
import java.util.List;

/**
 * 工时列表响应。
 *
 * <p>对应 {@code 04-api-contract.md} §9.2。形状是 {@code { items, total, totalHours }}。
 *
 * <p><strong>{@code totalHours} 是服务端算的求和</strong>：前端不需要自己加，
 * 也就不会出现「前端用 {@code double} 加、后端用 {@code BigDecimal} 加」
 * 两套口径。它也是详情接口 {@code actualHours} 的来源
 * （派生值不落列，{@code 02-domain-model.md} §6.4）。
 *
 * <p><strong>不分页的观感、但带 {@code total}</strong>：单条任务的工时记录数有限，
 * 应用层一次返回并附上求和结果。
 *
 * @param items      工时记录
 * @param total      记录条数
 * @param totalHours 工时合计
 */
public record TaskWorkLogListResponse(
        List<TaskWorkLogResponse> items, long total, BigDecimal totalHours) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TaskWorkLogListResponse from(TaskWorkLogListView view) {
        return new TaskWorkLogListResponse(
                view.items().stream().map(TaskWorkLogResponse::from).toList(),
                view.total(),
                view.totalHours());
    }
}
