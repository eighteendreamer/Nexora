package com.nexora.project.application.query;

import java.time.Instant;
import java.time.LocalDate;

/**
 * 项目统计读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §9。<strong>只统计 M06 自有数据</strong>：
 * 任务数、缺陷数、需求进度<strong>不在本读模型里</strong>——那需要 M06 依赖 M07/M08，
 * 而依赖方向禁止（{@code 01-module-design.md} §4.6.4）。
 *
 * <p><strong>响应形状刻意「看起来不完整」</strong>（决策 D68）：没有 {@code taskCount}。
 * 若给一个 {@code taskCount: 0}，使用者会以为「任务数为 0」是真的——
 * 缺字段会让人来问，错的字段不会。
 *
 * @param memberCount               成员总数（含 {@code INACTIVE}）
 * @param activeMemberCount         {@code ACTIVE} 成员数
 * @param ownerCount                {@code ACTIVE} 负责人数
 * @param cycleCount                迭代总数
 * @param activeCycle               当前进行中的迭代，没有时为 {@code null}
 * @param milestoneTotal            里程碑总数
 * @param milestoneCompleted        已完成里程碑数
 * @param milestoneCompletionRate   里程碑完成率；无里程碑时为 {@code null}（不是 0——
 *                                  0 会被读成「一个都没完成」，而事实是「没有里程碑」）
 * @param docLinkCount              文档链接数
 * @param customFieldCompletionRate 必填自定义字段的填写率；无必填字段时为 {@code null}
 * @param lastActivityAt            项目最后更新时间（<strong>不是</strong>「任务最后更新时间」，
 *                                  那在 M08）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record ProjectStatisticsView(
        long memberCount,
        long activeMemberCount,
        long ownerCount,
        long cycleCount,
        ActiveCycleView activeCycle,
        long milestoneTotal,
        long milestoneCompleted,
        Double milestoneCompletionRate,
        long docLinkCount,
        Double customFieldCompletionRate,
        Instant lastActivityAt) {

    /**
     * 进行中迭代的摘要。
     *
     * <p>只给「标识 + 名称 + 结束日期」：统计卡片上要显示「当前迭代：2026-S19（09-26 结束）」，
     * 返回整个迭代对象会让统计接口变成另一个详情接口。
     *
     * @param id      迭代标识
     * @param name    迭代名
     * @param endDate 结束日期
     */
    public record ActiveCycleView(long id, String name, LocalDate endDate) {
    }
}
