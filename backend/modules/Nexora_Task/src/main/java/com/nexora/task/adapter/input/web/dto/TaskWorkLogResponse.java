package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskWorkLogView;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 工时记录响应。
 *
 * <p>对应 {@code 04-api-contract.md} §9.2。
 *
 * <p><strong>{@code hours} 用 {@code BigDecimal}</strong>：M13 要<strong>求和</strong>，
 * 用 {@code double} 会引入二进制浮点的舍入误差（{@code 0.1 + 0.2} 不等于 {@code 0.3}）。
 * 列表里的 {@code totalHours} 与详情的 {@code actualHours} 都由它求和而来。
 *
 * <p><strong>{@code employeeId} 可以是当前用户之外的人</strong>：组长可以代记下属工时
 * （契约 §9.1）。它<strong>不是</strong>「谁记的」——「谁记的」在变更记录里。
 *
 * @param id         工时记录标识
 * @param employeeId 员工标识
 * @param workDate   工作日期
 * @param hours      工时
 * @param note       备注，可为 {@code null}
 * @param createdAt  登记时间
 * @param version    乐观锁版本
 */
public record TaskWorkLogResponse(
        long id,
        long employeeId,
        LocalDate workDate,
        BigDecimal hours,
        String note,
        Instant createdAt,
        long version) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TaskWorkLogResponse from(TaskWorkLogView view) {
        return new TaskWorkLogResponse(
                view.id(),
                view.employeeId(),
                view.workDate(),
                view.hours(),
                view.note(),
                view.createdAt(),
                view.version());
    }
}
