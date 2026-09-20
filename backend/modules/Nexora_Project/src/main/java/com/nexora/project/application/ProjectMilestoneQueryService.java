package com.nexora.project.application;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.application.query.ProjectMilestoneView;
import com.nexora.project.domain.model.MilestoneStatus;
import com.nexora.project.domain.model.ProjectMilestone;
import com.nexora.project.domain.repository.ProjectMilestoneRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 里程碑读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §5 的 {@code GET /projects/{id}/milestones}。
 *
 * <p><strong>排序固定为 {@code sortOrder} + {@code targetDate}</strong>（契约 §5）：
 * 里程碑是人工排序的清单，序号是主序；同序号时按目标日期排，
 * 让「没排过序」的里程碑也呈现稳定顺序（{@code null} 排在最后）。
 */
@Service
public class ProjectMilestoneQueryService {

    private final ProjectAccessGuard guard;
    private final ProjectMilestoneRepository milestoneRepository;

    /**
     * 构造服务。
     *
     * @param guard                项目访问守卫
     * @param milestoneRepository  里程碑仓储
     */
    public ProjectMilestoneQueryService(
            ProjectAccessGuard guard, ProjectMilestoneRepository milestoneRepository) {
        this.guard = guard;
        this.milestoneRepository = milestoneRepository;
    }

    /**
     * 查询项目的里程碑列表。
     *
     * @param projectId 项目标识
     * @param status    状态筛选（{@code OPEN} / {@code COMPLETED}），可为 {@code null}
     * @return 里程碑读模型列表（按序号 + 目标日期）
     * @throws NexoraException 项目不可见 / 状态值非法
     */
    @Transactional(readOnly = true)
    public List<ProjectMilestoneView> list(long projectId, String status) {
        long tenantId = guard.tenantId();
        guard.requireReadableProject(projectId);
        MilestoneStatus filter = milestoneStatusOf(status);
        return milestoneRepository.findByProject(tenantId, projectId).stream()
                .filter(milestone -> filter == null || milestone.status() == filter)
                .sorted(Comparator.comparingInt(ProjectMilestone::sortOrder)
                        .thenComparing(
                                ProjectMilestone::targetDate,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(ProjectMilestone::id))
                .map(ProjectMilestoneView::of)
                .toList();
    }

    /**
     * 解析里程碑状态筛选。
     *
     * @param status 状态字符串，可为 {@code null}（不过滤）
     * @return 状态枚举；{@code null} 表示不过滤
     * @throws NexoraException 状态值非法
     */
    private MilestoneStatus milestoneStatusOf(String status) {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status)) {
            return null;
        }
        try {
            return MilestoneStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "里程碑状态非法：" + status, ex);
        }
    }
}
