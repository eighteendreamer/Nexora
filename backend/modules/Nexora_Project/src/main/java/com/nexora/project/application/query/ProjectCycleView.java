package com.nexora.project.application.query;

import com.nexora.project.domain.model.ProjectCycle;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 迭代读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §4 的 {@code GET} 响应项。
 * 它<strong>不是领域对象</strong>：{@code startDate} / {@code endDate} 从
 * {@code DateRange} 值对象里摊平——契约里它们是两个平铺字段，
 * 而把 {@code DateRange} 直接序列化出去会让调用方依赖本模块的值对象形状。
 *
 * @param id        迭代标识
 * @param projectId 项目标识
 * @param name      迭代名称
 * @param goal      迭代目标，可为 {@code null}
 * @param status    迭代状态
 * @param startDate 开始日期
 * @param endDate   结束日期
 * @param closedAt  关闭时间；未关闭时为 {@code null}
 * @param createdAt 创建时间
 * @param updatedAt 更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record ProjectCycleView(
        Long id,
        long projectId,
        String name,
        String goal,
        String status,
        LocalDate startDate,
        LocalDate endDate,
        Instant closedAt,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 由迭代聚合构造读模型。
     *
     * @param cycle 迭代
     * @return 读模型
     */
    public static ProjectCycleView of(ProjectCycle cycle) {
        return new ProjectCycleView(
                cycle.id(),
                cycle.projectId(),
                cycle.name(),
                cycle.goal(),
                cycle.status().name(),
                cycle.dateRange().start(),
                cycle.dateRange().end(),
                cycle.closedAt(),
                cycle.createdAt(),
                cycle.updatedAt());
    }
}
