package com.nexora.task.application.query;

import java.math.BigDecimal;
import java.util.List;

/**
 * 工时列表读模型（对应 {@code GET /api/v1/tasks/{taskId}/work-logs}）。
 *
 * <p>对应 {@code 04-api-contract.md} §9.2。<strong>{@code totalHours} 是服务端算的
 * 求和</strong>（前端不需要自己加），它也是详情接口 {@code actualHours} 的来源。
 *
 * @param items      工时明细列表
 * @param total      明细条数
 * @param totalHours 工时合计
 */
public record TaskWorkLogListView(
        List<TaskWorkLogView> items, long total, BigDecimal totalHours) {
}
