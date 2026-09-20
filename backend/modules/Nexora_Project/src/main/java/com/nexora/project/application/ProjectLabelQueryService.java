package com.nexora.project.application;

import com.nexora.project.application.query.ProjectLabelView;
import com.nexora.project.domain.model.ProjectLabel;
import com.nexora.project.domain.repository.ProjectLabelRepository;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 标签读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §6.1 的 {@code GET /projects/{id}/labels}。
 *
 * <p><strong>标签是项目内私有的</strong>（{@code 02-domain-model.md} §6）：
 * 项目 A 的 {@code high} 与项目 B 的 {@code high} 是两个不同的标签。
 * 因此查询必须带 {@code projectId}，且<strong>没有</strong>「按编码跨项目查标签」的能力
 * ——契约 §2.2 的决策 D59 明确不做跨项目标签筛选。
 */
@Service
public class ProjectLabelQueryService {

    private final ProjectAccessGuard guard;
    private final ProjectLabelRepository labelRepository;

    /**
     * 构造服务。
     *
     * @param guard           项目访问守卫
     * @param labelRepository 标签仓储
     */
    public ProjectLabelQueryService(
            ProjectAccessGuard guard, ProjectLabelRepository labelRepository) {
        this.guard = guard;
        this.labelRepository = labelRepository;
    }

    /**
     * 查询项目的标签列表。
     *
     * @param projectId 项目标识
     * @return 标签读模型列表（按序号 + 编码）
     * @throws NexoraException 项目不可见
     */
    @Transactional(readOnly = true)
    public List<ProjectLabelView> list(long projectId) {
        long tenantId = guard.tenantId();
        guard.requireReadableProject(projectId);
        return labelRepository.findByProject(tenantId, projectId).stream()
                .sorted(Comparator.comparingInt(ProjectLabel::sortOrder)
                        .thenComparing(label -> label.code().value())
                        .thenComparing(ProjectLabel::id))
                .map(ProjectLabelView::of)
                .toList();
    }
}
