package com.nexora.project.application.command;

import java.time.LocalDate;

/**
 * 保存项目迭代命令（新建与更新共用）。
 *
 * <p>对应 {@code 04-api-contract.md} §4。新建时 {@code id} 为空（由调用方以
 * {@code null} 传入 {@code cycleId} 表达），更新时给出 {@code cycleId}。
 *
 * <p><strong>起止日期都必填</strong>：迭代是「时间盒」，没有起止的迭代无法排序、
 * 无法在时间线上渲染，也无法判断「当前进行中」。
 *
 * @param name      迭代名
 * @param goal      迭代目标，可为 {@code null}
 * @param startDate 起始日期
 * @param endDate   结束日期
 */
public record SaveProjectCycleCommand(
        String name,
        String goal,
        LocalDate startDate,
        LocalDate endDate) {
}
