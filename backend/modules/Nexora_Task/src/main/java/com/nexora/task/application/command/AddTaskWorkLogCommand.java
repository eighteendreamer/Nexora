package com.nexora.task.application.command;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 登记工时的命令（对应 {@code POST /api/v1/tasks/{taskId}/work-logs}）。
 *
 * <p>对应 {@code 04-api-contract.md} §9.1。{@code employeeId} <strong>允许不是当前用户</strong>
 * ——组长可以代记下属工时。权限点是 {@code task:worklog}（不是「只能记自己的」），
 * 这是刻意的：代记是真实需求，而「只能记自己的」会让每个组长都要有下属的账号。
 *
 * @param employeeId 登记工时的员工（必须是本租户在职员工）
 * @param workDate   工作日期（不晚于今天，应用层校验）
 * @param hours      工时（{@code (0, 24]}）
 * @param note       备注，可为 {@code null}（≤ 500）
 */
public record AddTaskWorkLogCommand(
        Long employeeId, LocalDate workDate, BigDecimal hours, String note) {
}
