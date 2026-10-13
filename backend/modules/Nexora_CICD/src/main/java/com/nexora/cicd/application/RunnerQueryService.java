package com.nexora.cicd.application;

import com.nexora.cicd.domain.model.CiPipeline;
import com.nexora.cicd.domain.repository.CiPipelineRepository;
import com.nexora.server.api.ServerQueryFacade;
import com.nexora.server.api.ServerSnapshot;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 执行器查询（{@code 04} §2.6 端点 24 —— M10 服务器的投影 + 使用情况）。
 *
 * <h2>⚠️ M10 不可用 → 空列表 + 降级标记（不是 5xx）</h2>
 * <p>与 M13/M17 的「读可降级」同款：runners 页是**只读投影**——
 * 展示不出服务器不改变世界，Web 层据此装配 {@code degradations}（前端显示
 * 「未取得执行器（见上方说明）」而不是空表）。
 *
 * <p>⚠️ 「被引用」是**本模块自己算的**（pipeline.runner_server_id 分组——
 * pipeline 数量级小，Java 侧分组）。
 */
@Component("ciRunnerQueryService")
public class RunnerQueryService {

    /** 投影的服务器条数上限（一次页面展示；超出登记为增强——v1 不翻页）。 */
    private static final int MAX_SERVERS = 200;

    private static final Logger log = LoggerFactory.getLogger(RunnerQueryService.class);

    private final CiPipelineRepository pipelineRepository;

    private final ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider;

    /**
     * 构造。
     *
     * @param pipelineRepository        流水线仓储（使用情况分组）
     * @param serverQueryFacadeProvider M10 门面（可降级）
     */
    public RunnerQueryService(
            CiPipelineRepository pipelineRepository,
            ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider) {
        this.pipelineRepository = pipelineRepository;
        this.serverQueryFacadeProvider = serverQueryFacadeProvider;
    }

    /**
     * 列出执行器（服务器投影 + 被哪些流水线引用）。
     *
     * @param tenantId 租户
     * @return 投影结果（{@code degraded} = M10 不可用）
     */
    public RunnerPage list(long tenantId) {
        ServerQueryFacade facade = serverQueryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("M10 服务器模块不可用，执行器投影降级为空列表（租户 {}）", tenantId);
            return new RunnerPage(List.of(), true);
        }

        Map<Long, List<RunnerView.UsedByPipeline>> usage = new HashMap<>();
        for (CiPipeline pipeline : pipelineRepository.findAll(tenantId)) {
            usage.computeIfAbsent(pipeline.runnerServerId(), key -> new ArrayList<>())
                    .add(new RunnerView.UsedByPipeline(pipeline.id(), pipeline.name().value()));
        }

        List<RunnerView> records = new ArrayList<>();
        for (ServerSnapshot server : facade.findPage(tenantId, 1, MAX_SERVERS)) {
            records.add(
                    new RunnerView(
                            server.id(),
                            server.name(),
                            server.isOnline(),
                            List.copyOf(usage.getOrDefault(server.id(), List.of()))));
        }
        return new RunnerPage(records, false);
    }

    /**
     * 投影结果（{@code degraded} 由 Web 层装配成 {@code degradations}）。
     *
     * @param records  执行器列表
     * @param degraded 是否降级（M10 不可用）
     */
    public record RunnerPage(List<RunnerView> records, boolean degraded) {
    }
}
