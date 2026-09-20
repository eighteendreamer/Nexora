package com.nexora.project.application;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.application.query.ProjectCycleView;
import com.nexora.project.domain.model.CycleStatus;
import com.nexora.project.domain.model.ProjectCycle;
import com.nexora.project.domain.repository.ProjectCycleRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 迭代读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §4 的 {@code GET /projects/{id}/cycles}。
 *
 * <p><strong>排序在服务端固定为 {@code startDate DESC}</strong>（契约 §4）：
 * 迭代是时间盒，「最近的在前」是唯一有意义的默认顺序；把它交给前端排序会让
 * 分页语义失效（前端只能对当页排序）。
 *
 * <p><strong>读不要求项目角色</strong>（§6.4）：可见性已经决定了「能看见哪些项目」，
 * 再要求 {@code ≥ VIEWER} 会产生「列表里看得见、点进去 403」。
 */
@Service
public class ProjectCycleQueryService {

    private final ProjectAccessGuard guard;
    private final ProjectCycleRepository cycleRepository;

    /**
     * 构造服务。
     *
     * @param guard           项目访问守卫
     * @param cycleRepository 迭代仓储
     */
    public ProjectCycleQueryService(
            ProjectAccessGuard guard, ProjectCycleRepository cycleRepository) {
        this.guard = guard;
        this.cycleRepository = cycleRepository;
    }

    /**
     * 查询项目的迭代列表。
     *
     * @param projectId 项目标识
     * @param status    状态筛选（{@code PLANNED} / {@code ACTIVE} / {@code COMPLETED}），可为 {@code null}
     * @return 迭代读模型列表（按开始日期倒序）
     * @throws NexoraException 项目不可见 / 状态值非法
     */
    @Transactional(readOnly = true)
    public List<ProjectCycleView> list(long projectId, String status) {
        long tenantId = guard.tenantId();
        guard.requireReadableProject(projectId);
        CycleStatus filter = cycleStatusOf(status);
        return cycleRepository.findByProject(tenantId, projectId).stream()
                .filter(cycle -> filter == null || cycle.status() == filter)
                .sorted(Comparator.comparing(
                                (ProjectCycle cycle) -> cycle.dateRange().start(),
                                Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(ProjectCycle::id, Comparator.reverseOrder()))
                .map(ProjectCycleView::of)
                .toList();
    }

    /**
     * 解析迭代状态筛选。
     *
     * @param status 状态字符串，可为 {@code null}（不过滤）
     * @return 状态枚举；{@code null} 表示不过滤
     * @throws NexoraException 状态值非法
     */
    private CycleStatus cycleStatusOf(String status) {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status)) {
            return null;
        }
        try {
            return CycleStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "迭代状态非法：" + status, ex);
        }
    }
}
