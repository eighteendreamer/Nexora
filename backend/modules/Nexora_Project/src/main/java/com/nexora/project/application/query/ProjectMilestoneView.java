package com.nexora.project.application.query;

import com.nexora.project.domain.model.ProjectMilestone;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 里程碑读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §5 的 {@code GET} 响应项。
 *
 * <p><strong>没有 {@code progress} 字段</strong>（契约 §5）：里程碑的进度在 M08
 * 由任务推导，M06 不存也不猜。请求里带 {@code progress} 会被忽略——
 * 契约里明确写「不支持」，避免使用者以为它生效了。
 *
 * @param id          里程碑标识
 * @param projectId   项目标识
 * @param name        里程碑名称
 * @param description 描述，可为 {@code null}
 * @param status      里程碑状态
 * @param targetDate  目标日期，可为 {@code null}
 * @param completedAt 完成时间；未完成时为 {@code null}
 * @param sortOrder   排序序号
 * @param createdAt   创建时间
 * @param updatedAt   更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record ProjectMilestoneView(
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
     * 由里程碑聚合构造读模型。
     *
     * @param milestone 里程碑
     * @return 读模型
     */
    public static ProjectMilestoneView of(ProjectMilestone milestone) {
        return new ProjectMilestoneView(
                milestone.id(),
                milestone.projectId(),
                milestone.name(),
                milestone.description(),
                milestone.status().name(),
                milestone.targetDate(),
                milestone.completedAt(),
                milestone.sortOrder(),
                milestone.createdAt(),
                milestone.updatedAt());
    }
}
