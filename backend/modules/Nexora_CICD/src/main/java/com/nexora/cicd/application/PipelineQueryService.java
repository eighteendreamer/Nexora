package com.nexora.cicd.application;

import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.CiPipeline;
import com.nexora.cicd.domain.model.GitRepository;
import com.nexora.cicd.domain.repository.CiPipelineRepository;
import com.nexora.cicd.domain.repository.GitRepositoryRepository;
import com.nexora.cicd.domain.repository.PipelineRunRepository;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.api.ServerQueryFacade;
import com.nexora.server.api.ServerSnapshot;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 流水线查询（{@code 04} §2.2 端点 6 / 8 —— 列表 / 详情）。
 *
 * <h2>⚠️ 两个补齐字段的降级口径</h2>
 * <ul>
 *   <li>{@code repositoryName}：本模块自己的表——**一定拿得到**；</li>
 *   <li>{@code runnerServerName}：经 M10 {@code findByIds} 批量补齐——
 *       **M10 不可用 → {@code null} + 降级标记**（前端回落显示 {@code #<id>}），
 *       与 M13/M17 的「读可降级」同款；</li>
 *   <li>{@code lastRun}：本模块的 run 表——**每次是索引点查**
 *       （{@code idx_ci_run_pipeline_recent}，N ≤ 每页条数）。</li>
 * </ul>
 */
@Component("ciPipelineQueryService")
public class PipelineQueryService {

    /** 每页条数上限（照 M13/M17）。 */
    public static final int MAX_PAGE_SIZE = 100;

    private static final Logger log = LoggerFactory.getLogger(PipelineQueryService.class);

    private final CiPipelineRepository pipelineRepository;

    private final GitRepositoryRepository repositoryRepository;

    private final PipelineRunRepository runRepository;

    private final ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider;

    /**
     * 构造。
     *
     * @param pipelineRepository        流水线仓储
     * @param repositoryRepository      仓库仓储（repositoryName 补齐）
     * @param runRepository             运行仓储（lastRun）
     * @param serverQueryFacadeProvider M10 门面（runnerServerName 补齐；可降级）
     */
    public PipelineQueryService(
            CiPipelineRepository pipelineRepository,
            GitRepositoryRepository repositoryRepository,
            PipelineRunRepository runRepository,
            ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider) {
        this.pipelineRepository = pipelineRepository;
        this.repositoryRepository = repositoryRepository;
        this.runRepository = runRepository;
        this.serverQueryFacadeProvider = serverQueryFacadeProvider;
    }

    /**
     * 分页列表（含 lastRun 与两个补齐字段）。
     *
     * @param tenantId 租户
     * @param page     页码（从 1 起）
     * @param pageSize 每页条数（1–{@value #MAX_PAGE_SIZE}）
     * @return 分页结果
     */
    public PipelinePage list(long tenantId, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, pageSize), MAX_PAGE_SIZE);
        List<CiPipeline> rows =
                pipelineRepository.findPage(tenantId, (safePage - 1) * safeSize, safeSize);

        Map<Long, String> repositoryNames = repositoryNames(tenantId, rows);
        Map<Long, String> serverNames = serverNames(tenantId, rows);
        boolean degraded = serverNames == null;

        List<PipelineView> records = new ArrayList<>(rows.size());
        for (CiPipeline pipeline : rows) {
            records.add(
                    new PipelineView(
                            pipeline.id(),
                            pipeline.name().value(),
                            pipeline.repositoryId(),
                            repositoryNames.get(pipeline.repositoryId()),
                            pipeline.triggers(),
                            pipeline.runnerServerId(),
                            degraded ? null : serverNames.get(pipeline.runnerServerId()),
                            pipeline.enabled(),
                            pipeline.version(),
                            pipeline.revisionNo(),
                            runRepository
                                    .findLatestByPipeline(tenantId, pipeline.id())
                                    .map(PipelineView.LastRun::from)
                                    .orElse(null),
                            pipeline.projectId()));
        }
        return new PipelinePage(
                records, safePage, safeSize, pipelineRepository.count(tenantId), degraded);
    }

    /**
     * 详情（{@code 04} 端点 8）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 详情视图
     */
    public PipelineDetailView detail(long tenantId, long id) {
        return detailOf(tenantId, requireExisting(tenantId, id));
    }

    /**
     * 取存在的流水线（404 语义的唯一实现）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     * @throws NexoraException 不存在（404——跨租户与软删**不区分**）
     */
    public CiPipeline requireExisting(long tenantId, long id) {
        return pipelineRepository
                .findById(tenantId, id)
                .orElseThrow(() -> new NexoraException(CiErrorCode.CI_PIPELINE_NOT_FOUND, "流水线不存在"));
    }

    /**
     * 详情视图（命令服务保存后的响应用）。
     *
     * @param tenantId 租户
     * @param pipeline 聚合
     * @return 详情视图
     */
    public PipelineDetailView detailOf(long tenantId, CiPipeline pipeline) {
        Map<Long, String> repositoryNames = repositoryNames(tenantId, List.of(pipeline));
        Map<Long, String> serverNames = serverNames(tenantId, List.of(pipeline));
        return new PipelineDetailView(
                pipeline.id(),
                pipeline.name().value(),
                pipeline.repositoryId(),
                repositoryNames.get(pipeline.repositoryId()),
                pipeline.yamlText(),
                pipeline.revisionNo(),
                pipeline.triggers(),
                pipeline.runnerServerId(),
                serverNames == null ? null : serverNames.get(pipeline.runnerServerId()),
                pipeline.enabled(),
                pipeline.version(),
                pipeline.createdAt(),
                pipeline.updatedAt(),
                pipeline.projectId());
    }

    // ────────────────────────── 内部 ──────────────────────────

    private Map<Long, String> repositoryNames(long tenantId, List<CiPipeline> rows) {
        Set<Long> ids = rows.stream().map(CiPipeline::repositoryId).collect(java.util.stream.Collectors.toSet());
        Map<Long, String> names = new HashMap<>();
        for (GitRepository repository : repositoryRepository.findByIds(tenantId, ids)) {
            names.put(repository.id(), repository.name().value());
        }
        return names;
    }

    /** M10 批量补齐；**不可用 → {@code null}**（调用方据此置降级标记）。 */
    private Map<Long, String> serverNames(long tenantId, List<CiPipeline> rows) {
        ServerQueryFacade facade = serverQueryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("M10 服务器模块不可用，runnerServerName 降级为 null（租户 {}）", tenantId);
            return null;
        }
        Collection<Long> ids = rows.stream().map(CiPipeline::runnerServerId).collect(java.util.stream.Collectors.toSet());
        Map<Long, String> names = new HashMap<>();
        for (ServerSnapshot snapshot : facade.findByIds(tenantId, ids)) {
            names.put(snapshot.id(), snapshot.name());
        }
        return names;
    }

    /**
     * 分页结果（{@code degraded} = runnerServerName 不可用——Web 层据此装配 degradations）。
     *
     * @param records  记录
     * @param page     页码
     * @param pageSize 每页条数
     * @param total    总数
     * @param degraded 是否降级
     */
    public record PipelinePage(
            List<PipelineView> records, int page, int pageSize, long total, boolean degraded) {
    }
}
