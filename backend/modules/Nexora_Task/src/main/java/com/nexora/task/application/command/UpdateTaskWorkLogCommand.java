package com.nexora.task.application.command;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 修改工时的命令（对应 {@code PATCH /api/v1/tasks/{taskId}/work-logs/{workLogId}}）。
 *
 * <p>对应 {@code 04-api-contract.md} §9 的端点 3。字段全部可选，
 * 但请求体里<strong>至少提供一个</strong>才构成一次修改。
 *
 * <p>{@code employeeId} <strong>不可改</strong>：工时归属人一旦记录就固定，
 * 改它等于把一条工时从一个人的账上挪到另一个人的账上。
 *
 * @param workDate 新工作日期，可为 {@code null}（不修改）
 * @param hours    新工时，可为 {@code null}（不修改）
 * @param note     新备注，可为 {@code null}（不修改）
 * @param version  乐观锁版本（必填）
 */
public record UpdateTaskWorkLogCommand(
        LocalDate workDate, BigDecimal hours, String note, Long version) {
}
