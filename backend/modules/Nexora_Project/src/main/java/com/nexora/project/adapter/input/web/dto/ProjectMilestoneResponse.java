package com.nexora.project.adapter.input.web.dto;

import com.nexora.project.application.query.ProjectMilestoneView;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 里程碑响应。
 *
 * <p>对应 {@code 04-api-contract.md} §5。
 *
 * <p><strong>没有 {@code progress}</strong>：里程碑的进度在 M08 由任务推导，
 * M06 不存也不猜（{@code 02-domain-model.md} §5）。响应里给一个
 * {@code progress: 0} 会让人以为「进度真的是 0」，而事实是「M06 不知道」。
 *
 * @param id          里程碑标识
 * @param projectId   项目标识
 * @param name        里程碑名称
 * @param description 描述，可为 {@code null}
 * @param status      状态（{@code OPEN} / {@code COMPLETED}）
 * @param targetDate  目标日期，可为 {@code null}
 * @param completedAt 完成时间，未完成时为 {@code null}
 * @param sortOrder   排序序号
 * @param createdAt   创建时间
 * @param updatedAt   更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record ProjectMilestoneResponse(
        Long id,
        long projectId,
        String name,
        String description,
        String status,
        LocalDate targetDate,
        Instant completedAt,
        int sortOrder,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 由读模型构造响应。
     *
     * @param view 里程碑读模型
     * @return 响应
     */
    public static ProjectMilestoneResponse from(ProjectMilestoneView view) {
        return new ProjectMilestoneResponse(
                view.id(),
                view.projectId(),
                view.name(),
                view.description(),
                view.status(),
                view.targetDate(),
                view.completedAt(),
                view.sortOrder(),
                view.createdAt(),
                view.updatedAt());
    }
}
