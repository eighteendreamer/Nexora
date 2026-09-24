package com.nexora.task.application.query;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 工时读模型（对应 {@code GET /api/v1/tasks/{taskId}/work-logs}）。
 *
 * <p>对应 {@code 04-api-contract.md} §9.2。
 *
 * @param id        工时记录标识
 * @param employeeId 登记工时的员工标识
 * @param workDate  工作日期
 * @param hours     工时
 * @param note      备注，可为 {@code null}
 * @param createdAt 创建时间
 * @param version   乐观锁版本
 */
public record TaskWorkLogView(
        long id,
        long employeeId,
        LocalDate workDate,
        BigDecimal hours,
        String note,
        Instant createdAt,
        long version) {
}
