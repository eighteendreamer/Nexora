package com.nexora.task.application.query;

/**
 * 迭代读模型（看板响应里的 {@code cycle} 字段）。
 *
 * <p>对应 {@code 04-api-contract.md} §5.4。它来自
 * {@code ProjectQueryFacade.cyclesOf}（M06 的 Javadoc 原文：「供 M08 的迭代看板」）
 * ——<strong>不在 M08 的表里</strong>，M08 只存 {@code cycle_id}。
 *
 * @param id        迭代标识
 * @param name      迭代名称
 * @param status    迭代状态
 * @param startDate 开始日期（ISO-8601 date），可为 {@code null}
 * @param endDate   结束日期（ISO-8601 date），可为 {@code null}
 */
public record TaskCycleView(
        long id, String name, String status, String startDate, String endDate) {
}
