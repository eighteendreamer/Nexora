package com.nexora.project.adapter.input.web.dto;

import com.nexora.project.application.query.ProjectStatisticsView;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 项目统计响应。
 *
 * <p>对应 {@code 04-api-contract.md} §9。
 *
 * <p><strong>只统计 M06 自有数据</strong>（决策 D68）：<strong>没有</strong>
 * {@code taskCount} / {@code doneRate}。响应形状刻意「看起来不完整」——
 * 给一个 {@code taskCount: 0} 会让人以为「任务数为 0」是真的，而缺字段会让人来问。
 *
 * <p><strong>{@code lastActivityAt} 是项目自己的 {@code updated_at}</strong>，
 * 不是「任务最后更新时间」（那在 M08）。契约里写清了，否则会被误解。
 *
 * <p><strong>{@code milestoneCompletionRate} / {@code customFieldCompletionRate}
 * 可能为 {@code null}</strong>：无里程碑 / 无必填字段时是 {@code null} 而不是 {@code 0}——
 * {@code 0} 会被读成「一个都没完成」，而事实是「没有可完成的对象」。
 *
 * @param memberCount               成员总数（含 {@code INACTIVE}）
 * @param activeMemberCount         {@code ACTIVE} 成员数
 * @param ownerCount                {@code ACTIVE} 负责人数
 * @param cycleCount                迭代总数
 * @param activeCycle               当前进行中的迭代，没有时为 {@code null}
 * @param milestoneTotal            里程碑总数
 * @param milestoneCompleted        已完成里程碑数
 * @param milestoneCompletionRate   里程碑完成率，无里程碑时为 {@code null}
 * @param docLinkCount              文档链接数
 * @param customFieldCompletionRate 必填自定义字段填写率，无必填字段时为 {@code null}
 * @param lastActivityAt            项目最后更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record ProjectStatisticsResponse(
        long memberCount,
        long activeMemberCount,
        long ownerCount,
        long cycleCount,
        ActiveCycleResponse activeCycle,
        long milestoneTotal,
        long milestoneCompleted,
        Double milestoneCompletionRate,
        long docLinkCount,
        Double customFieldCompletionRate,
        Instant lastActivityAt) {

    /**
     * 进行中迭代的摘要。
     *
     * <p>只给「标识 + 名称 + 结束日期」：统计卡片上要显示
     * 「当前迭代：2026-S19（09-26 结束）」，返回整个迭代对象会让统计接口变成
     * 另一个详情接口。
     *
     * @param id      迭代标识
     * @param name    迭代名
     * @param endDate 结束日期
     */
    public record ActiveCycleResponse(long id, String name, LocalDate endDate) {
    }

    /**
     * 由读模型构造响应。
     *
     * @param view 统计读模型
     * @return 响应
     */
    public static ProjectStatisticsResponse from(ProjectStatisticsView view) {
        var activeCycle = view.activeCycle() == null
                ? null
                : new ActiveCycleResponse(
                        view.activeCycle().id(),
                        view.activeCycle().name(),
                        view.activeCycle().endDate());
        return new ProjectStatisticsResponse(
                view.memberCount(),
                view.activeMemberCount(),
                view.ownerCount(),
                view.cycleCount(),
                activeCycle,
                view.milestoneTotal(),
                view.milestoneCompleted(),
                view.milestoneCompletionRate(),
                view.docLinkCount(),
                view.customFieldCompletionRate(),
                view.lastActivityAt());
    }
}
