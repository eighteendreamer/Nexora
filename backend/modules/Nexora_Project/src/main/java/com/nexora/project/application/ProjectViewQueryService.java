package com.nexora.project.application;

import com.nexora.project.application.query.ProjectSavedView;
import com.nexora.project.domain.repository.ProjectViewRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目视图读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §6.2 的 {@code GET /projects/{id}/views}。
 *
 * <p><strong>私有视图的可见性在 SQL 里完成</strong>（{@code shared = true OR owner_id = ?}），
 * 因此本类<strong>不做任何内存过滤</strong>：过滤进 SQL 意味着「查不到」就是「不可见」，
 * 调用方不会因为忘了加条件而把别人的私有视图返回出去——而这类错误不会报错。
 *
 * <p><strong>无账号的调用方</strong>（如平台管理员没有员工档案）能看到的视图集合
 * 是「所有共享视图」：{@code owner_id} 不可能等于空账号，因此他的私有视图集合为空。
 * 这是刻意的——私有视图的可见性锚定账号，账号为空就不该有私有视图。
 */
@Service
public class ProjectViewQueryService {

    private final ProjectAccessGuard guard;
    private final ProjectViewRepository viewRepository;

    /**
     * 构造服务。
     *
     * @param guard          项目访问守卫
     * @param viewRepository 视图仓储
     */
    public ProjectViewQueryService(
            ProjectAccessGuard guard, ProjectViewRepository viewRepository) {
        this.guard = guard;
        this.viewRepository = viewRepository;
    }

    /**
     * 查询调用方可见的项目视图列表。
     *
     * @param projectId 项目标识
     * @return 视图读模型列表（共享视图 + 自己的私有视图，按标识）
     * @throws NexoraException 项目不可见
     */
    @Transactional(readOnly = true)
    public List<ProjectSavedView> list(long projectId) {
        long tenantId = guard.tenantId();
        guard.requireReadableProject(projectId);
        String viewerId = guard.currentUserIdValue().orElse(null);
        return viewRepository.findByProject(tenantId, projectId, viewerId).stream()
                .map(ProjectSavedView::of)
                .toList();
    }
}
