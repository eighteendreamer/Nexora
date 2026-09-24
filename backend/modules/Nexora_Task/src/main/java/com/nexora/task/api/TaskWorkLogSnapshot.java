package com.nexora.task.api;

import java.math.BigDecimal;

/**
 * 任务工时明细只读快照（跨模块契约）。
 *
 * <p>对应 {@code 04-api-contract.md} §13.3。供 M13（报表汇总）引用工时，
 * 是<strong>本模块唯一对外暴露的工时数据形态</strong>。
 *
 * <p><strong>为什么 {@code hours} 是 {@code BigDecimal} 而不是 {@code String}</strong>：
 * M13 要<strong>求和</strong>，用字符串会让每个调用方各自解析
 * （而解析的舍入方式可能不同 → 两套汇总口径）。
 * <strong>这是与 {@link TaskSnapshot} 的日期字段用 {@code String} 相反的选择</strong>，
 * 理由见 {@code 06-event-contract.md} §3.4：
 * 「<strong>简单类型</strong>」的目标是「调用方不需要引入额外约定」，而不是「一律用 String」。
 * {@code BigDecimal} 是 JDK 类型，不引入约定；而 {@code LocalDate} 会让调用方关心时区。
 *
 * @param id        工时记录标识
 * @param tenantId  租户标识
 * @param taskId    所属任务标识
 * @param projectId 所属项目标识（冗余自任务，供 M13 按项目聚合而不必回查任务）
 * @param employeeId 登记工时的员工标识
 * @param workDate  工作日期（ISO-8601 date）
 * @param hours     工时（{@code numeric(5,2)}，取值 {@code (0, 24]}）
 * @param note      备注，可为 {@code null}
 */
public record TaskWorkLogSnapshot(
        long id,
        long tenantId,
        long taskId,
        long projectId,
        long employeeId,
        String workDate,
        BigDecimal hours,
        String note) {
}
