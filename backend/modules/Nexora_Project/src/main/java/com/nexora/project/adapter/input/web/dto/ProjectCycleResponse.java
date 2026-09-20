package com.nexora.project.adapter.input.web.dto;

import com.nexora.project.application.query.ProjectCycleView;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 迭代响应。
 *
 * <p>对应 {@code 04-api-contract.md} §4。{@code startDate} / {@code endDate} 是摊平字段
 * ——{@code DateRange} 是本模块的值对象，直接序列化出去会让调用方依赖它的形状。
 *
 * @param id        迭代标识
 * @param projectId 项目标识
 * @param name      迭代名
 * @param goal      迭代目标，可为 {@code null}
 * @param status    迭代状态（{@code PLANNED} / {@code ACTIVE} / {@code COMPLETED}）
 * @param startDate 起始日期
 * @param endDate   结束日期
 * @param closedAt  关闭时间，未关闭时为 {@code null}
 * @param createdAt 创建时间
 * @param updatedAt 更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record ProjectCycleResponse(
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
     * 由读模型构造响应。
     *
     * @param view 迭代读模型
     * @return 响应
     */
    public static ProjectCycleResponse from(ProjectCycleView view) {
        return new ProjectCycleResponse(
                view.id(),
                view.projectId(),
                view.name(),
                view.goal(),
                view.status(),
                view.startDate(),
                view.endDate(),
                view.closedAt(),
                view.createdAt(),
                view.updatedAt());
    }
}
