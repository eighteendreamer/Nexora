package com.nexora.project.application;

import com.nexora.project.application.query.ProjectDocLinkView;
import com.nexora.project.domain.model.ProjectDocLink;
import com.nexora.project.domain.repository.ProjectDocLinkRepository;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 文档链接读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §8 的 {@code GET /projects/{id}/doc-links}。
 *
 * <p><strong>只返回链接，不返回文档内容</strong>（决策 D6）：M06 存的是
 * 「标题 + 外部地址 + 排序」，文档本身在外部系统。任何「顺便抓一下标题」
 * 的想法都会引入出网请求与 SSRF 面。
 */
@Service
public class ProjectDocLinkQueryService {

    private final ProjectAccessGuard guard;
    private final ProjectDocLinkRepository docLinkRepository;

    /**
     * 构造服务。
     *
     * @param guard               项目访问守卫
     * @param docLinkRepository   文档链接仓储
     */
    public ProjectDocLinkQueryService(
            ProjectAccessGuard guard, ProjectDocLinkRepository docLinkRepository) {
        this.guard = guard;
        this.docLinkRepository = docLinkRepository;
    }

    /**
     * 查询项目的文档链接列表。
     *
     * @param projectId 项目标识
     * @return 文档链接读模型列表（按序号 + 标识）
     * @throws NexoraException 项目不可见
     */
    @Transactional(readOnly = true)
    public List<ProjectDocLinkView> list(long projectId) {
        long tenantId = guard.tenantId();
        guard.requireReadableProject(projectId);
        return docLinkRepository.findByProject(tenantId, projectId).stream()
                .sorted(Comparator.comparingInt(ProjectDocLink::sortOrder)
                        .thenComparing(ProjectDocLink::id))
                .map(ProjectDocLinkView::of)
                .toList();
    }
}
