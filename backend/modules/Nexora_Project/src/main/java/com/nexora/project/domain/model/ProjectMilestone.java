package com.nexora.project.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/**
 * 项目里程碑（聚合根：目标节点）。
 *
 * <p><strong>刻意没有「进度百分比」字段</strong>（决策 D28）：自动进度需要读 M08 的任务完成度
 * （依赖方向禁止），而手动维护的进度会与真实情况脱节——<strong>脱节的进度比没有进度更糟</strong>，
 * 因为它会让人以为「看到了事实」。
 *
 * <p>里程碑的完成率如果需要，由「已完成的里程碑数 / 总里程碑数」推导（一个聚合内可算的事实）。
 *
 * <p><strong>{@code COMPLETED} 允许回退为 {@code OPEN}</strong>（决策见 {@link MilestoneStatus}）。
 *
 * @param id          主键，未持久化时为 {@code null}
 * @param tenantId    租户标识
 * @param projectId   所属项目
 * @param name        名称，长度 ≤ 128
 * @param description 描述，可为 {@code null}，长度 ≤ 2000
 * @param status      状态
 * @param targetDate  目标日期，可为 {@code null}
 * @param completedAt 完成时间；{@code status = COMPLETED} 时必有
 * @param sortOrder   排序序号，≥ 0
 * @param createdAt   创建时间
 * @param createdBy   创建人
 * @param updatedAt   更新时间
 * @param updatedBy   更新人
 */
public record ProjectMilestone(
        Long id,
        long tenantId,
        long projectId,
        String name,
        String description,
        MilestoneStatus status,
        LocalDate targetDate,
        Instant completedAt,
        int sortOrder,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        String updatedBy) {

    /** 名称最大长度，与库层 {@code project_milestone.name varchar(128)} 一致。 */
    public static final int MAX_NAME_LENGTH = 128;

    /** 描述最大长度，与库层 {@code project_milestone.description varchar(2000)} 一致。 */
    public static final int MAX_DESCRIPTION_LENGTH = 2000;

    /**
     * 构造里程碑并校验不变式。
     *
     * @throws NexoraException 名称为空或超长、描述超长、排序为负，或状态与完成时间不一致
     */
    public ProjectMilestone {
        Objects.requireNonNull(status, "里程碑状态不能为空");
        assertName(name);
        if (description != null && description.length() > MAX_DESCRIPTION_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "里程碑描述长度不能超过 " + MAX_DESCRIPTION_LENGTH
                            + "，实际：" + description.length());
        }
        if (sortOrder < 0) {
            // 与库层 ck_project_milestone_sort_order 同一语义
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "里程碑排序序号不能为负，实际：" + sortOrder);
        }
        if ((status == MilestoneStatus.COMPLETED) != (completedAt != null)) {
            // 与库层 ck_project_milestone_completed_consistency 同一语义
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "里程碑状态与完成时间必须同时成立或同时不成立，当前 status=" + status
                            + "、completedAt=" + completedAt);
        }
    }

    /**
     * 新建里程碑（{@code OPEN}）。
     *
     * @param tenantId    租户标识
     * @param projectId   项目标识
     * @param name        名称
     * @param description 描述，可为 {@code null}
     * @param targetDate  目标日期，可为 {@code null}
     * @param sortOrder   排序序号
     * @param operator    操作人
     * @return 新里程碑
     */
    public static ProjectMilestone create(
            long tenantId,
            long projectId,
            String name,
            String description,
            LocalDate targetDate,
            int sortOrder,
            String operator) {
        Instant now = Instant.now();
        return new ProjectMilestone(
                null, tenantId, projectId, name, description, MilestoneStatus.OPEN,
                targetDate, null, sortOrder, now, operator, now, operator);
    }

    /**
     * 完成里程碑。
     *
     * @param operator 操作人
     * @return 完成后的里程碑
     * @throws NexoraException 已是 {@code COMPLETED}
     */
    public ProjectMilestone complete(String operator) {
        if (status == MilestoneStatus.COMPLETED) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "里程碑已完成，不能重复完成");
        }
        return withStatus(MilestoneStatus.COMPLETED, Instant.now(), operator);
    }

    /**
     * 重开里程碑（{@code COMPLETED → OPEN}）。
     *
     * <p>允许重开是刻意的（见 {@link MilestoneStatus}）：里程碑常被「提前庆祝」后
     * 又发现没做完，禁止回退会让人<strong>不敢点完成</strong>——那比「点了又撤回」更糟。
     *
     * @param operator 操作人
     * @return 重开后的里程碑
     * @throws NexoraException 当前不是 {@code COMPLETED}
     */
    public ProjectMilestone reopen(String operator) {
        if (status != MilestoneStatus.COMPLETED) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "里程碑未完成，无需重开");
        }
        return withStatus(MilestoneStatus.OPEN, null, operator);
    }

    /**
     * 更新基本信息（名称 / 描述 / 目标日期 / 排序）。
     *
     * @param newName        新名称
     * @param newDescription 新描述，可为 {@code null}
     * @param newTargetDate  新目标日期，可为 {@code null}
     * @param newSortOrder   新排序序号
     * @param operator       操作人
     * @return 变更后的里程碑
     */
    public ProjectMilestone updateBasicInfo(
            String newName,
            String newDescription,
            LocalDate newTargetDate,
            int newSortOrder,
            String operator) {
        return new ProjectMilestone(
                id, tenantId, projectId, newName, newDescription, status,
                newTargetDate, completedAt, newSortOrder, createdAt, createdBy,
                Instant.now(), operator);
    }

    /**
     * 是否已完成。
     *
     * @return {@code COMPLETED} 返回 {@code true}
     */
    public boolean isCompleted() {
        return status == MilestoneStatus.COMPLETED;
    }

    private ProjectMilestone withStatus(
            MilestoneStatus next, Instant nextCompletedAt, String operator) {
        return new ProjectMilestone(
                id, tenantId, projectId, name, description, next,
                targetDate, nextCompletedAt, sortOrder, createdAt, createdBy,
                Instant.now(), operator);
    }

    private static void assertName(String name) {
        String trimmed = name == null ? null : name.trim();
        if (trimmed == null || trimmed.isEmpty()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "里程碑名称不能为空");
        }
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "里程碑名称长度不能超过 " + MAX_NAME_LENGTH + "，实际：" + trimmed.length());
        }
    }
}
