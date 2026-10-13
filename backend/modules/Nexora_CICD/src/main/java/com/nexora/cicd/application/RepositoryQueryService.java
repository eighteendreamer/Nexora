package com.nexora.cicd.application;

import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.GitRepository;
import com.nexora.cicd.domain.repository.GitRepositoryRepository;
import com.nexora.core.common.exception.NexoraException;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 仓库查询（{@code 04} §2.1 端点 1 —— 列表）。
 *
 * <p>⚠️ **404 语义的唯一实现**（{@link #requireExisting}）——命令服务与触发路径都经它，
 * 避免「有的地方翻成 404、有的地方当成 400」。
 */
@Component("ciRepositoryQueryService")
public class RepositoryQueryService {

    /** 每页条数上限（照 M13/M17 的 {@code MAX_PAGE_SIZE}）。 */
    public static final int MAX_PAGE_SIZE = 100;

    private final GitRepositoryRepository repositoryRepository;

    /**
     * 构造。
     *
     * @param repositoryRepository 仓库仓储
     */
    public RepositoryQueryService(GitRepositoryRepository repositoryRepository) {
        this.repositoryRepository = repositoryRepository;
    }

    /**
     * 分页列表。
     *
     * @param tenantId 租户
     * @param page     页码（从 1 起）
     * @param pageSize 每页条数（1–{@value #MAX_PAGE_SIZE}）
     * @return 分页结果
     */
    public RepositoryPage list(long tenantId, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, pageSize), MAX_PAGE_SIZE);
        List<RepositoryView> records =
                repositoryRepository.findPage(tenantId, (safePage - 1) * safeSize, safeSize).stream()
                        .map(RepositoryView::from)
                        .toList();
        return new RepositoryPage(records, safePage, safeSize, repositoryRepository.count(tenantId));
    }

    /**
     * 取存在的仓库（404 语义的唯一实现）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     * @throws NexoraException 不存在（404——跨租户与软删**不区分**）
     */
    public GitRepository requireExisting(long tenantId, long id) {
        return repositoryRepository
                .findById(tenantId, id)
                .orElseThrow(() -> new NexoraException(CiErrorCode.CI_REPOSITORY_NOT_FOUND, "仓库不存在"));
    }

    /**
     * 视图（命令服务的响应装配用）。
     *
     * @param repository 聚合
     * @return 视图
     */
    public RepositoryView viewOf(GitRepository repository) {
        return RepositoryView.from(repository);
    }

    /**
     * 分页结果（与全平台 {@code PageResult} 同形——由 Web 层包信封）。
     *
     * @param records  记录
     * @param page     页码
     * @param pageSize 每页条数
     * @param total    总数
     */
    public record RepositoryPage(List<RepositoryView> records, int page, int pageSize, long total) {
    }
}
