package com.nexora.deployment.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.PageResult;
import com.nexora.deployment.domain.DeployErrorCode;
import com.nexora.deployment.domain.model.DeployTarget;
import com.nexora.deployment.domain.repository.DeployTargetRepository;
import com.nexora.server.api.ServerQueryFacade;
import com.nexora.server.api.ServerSnapshot;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 部署目标查询（{@code 04} §2.2 端点 4 / 6）。
 *
 * <h2>⚠️ M10 不可用 → 读可降级</h2>
 * <p>{@code serverName} 为空 + 顶层 {@code degradations}，而不是整个列表 500
 * （{@code MEMORY.md} 4.3：读可降级、写必须失败）。
 * 与 M14 的 {@code runnerServerName} 同一取舍。
 */
@Component("deployTargetQueryService")
public class DeployTargetQueryService {

    private static final Logger log = LoggerFactory.getLogger(DeployTargetQueryService.class);

    private final DeployTargetRepository targetRepository;

    private final EnvironmentQueryService environmentQueryService;

    private final ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider;

    /**
     * 构造。
     *
     * @param targetRepository          目标仓储
     * @param environmentQueryService   环境查询（名称补齐）
     * @param serverQueryFacadeProvider M10 门面（服务器名补齐；可降级）
     */
    public DeployTargetQueryService(
            DeployTargetRepository targetRepository,
            EnvironmentQueryService environmentQueryService,
            ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider) {
        this.targetRepository = targetRepository;
        this.environmentQueryService = environmentQueryService;
        this.serverQueryFacadeProvider = serverQueryFacadeProvider;
    }

    /**
     * 分页查。
     *
     * @param tenantId      租户
     * @param environmentId 环境（可空 = 全部）
     * @param page          页码（从 1 开始）
     * @param pageSize      每页条数
     * @return 分页结果（含降级标记）
     */
    @Transactional(readOnly = true)
    public TargetPage page(long tenantId, Long environmentId, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, pageSize);
        long total = targetRepository.count(tenantId, environmentId);
        List<DeployTarget> targets =
                targetRepository.findPage(tenantId, environmentId, (safePage - 1) * safeSize, safeSize);
        boolean degraded = false;

        Map<Long, String> serverNames = new HashMap<>();
        ServerQueryFacade facade = serverQueryFacadeProvider.getIfAvailable();
        if (facade == null) {
            degraded = !targets.isEmpty();
            if (degraded) {
                log.warn("服务器模块不可用——部署目标的服务器名未取得（租户 {}）", tenantId);
            }
        } else {
            Set<Long> serverIds = targets.stream().map(DeployTarget::serverId).collect(Collectors.toSet());
            if (!serverIds.isEmpty()) {
                for (ServerSnapshot server : facade.findByIds(tenantId, serverIds)) {
                    serverNames.put(server.id(), server.name());
                }
            }
        }
        Map<Long, String> environmentNames = new HashMap<>();
        List<TargetView> records = targets.stream()
                .map(target -> TargetView.of(
                        target,
                        environmentNames.computeIfAbsent(
                                target.environmentId(),
                                id -> environmentQueryService.nameOf(tenantId, id)),
                        serverNames.get(target.serverId())))
                .toList();
        return new TargetPage(
                PageResult.of(records, safePage, safeSize, total), degraded);
    }

    /**
     * 详情。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 视图
     * @throws NexoraException 不存在 / 软删 / 跨租户（404）
     */
    @Transactional(readOnly = true)
    public TargetView detail(long tenantId, long id) {
        DeployTarget target = requireExisting(tenantId, id);
        return view(tenantId, target);
    }

    /**
     * 取目标或 404。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     * @throws NexoraException 不存在 / 软删 / 跨租户（404 —— **刻意不区分**）
     */
    @Transactional(readOnly = true)
    public DeployTarget requireExisting(long tenantId, long id) {
        return targetRepository
                .findById(tenantId, id)
                .orElseThrow(() -> new NexoraException(
                        DeployErrorCode.DEPLOY_TARGET_NOT_FOUND, "部署目标不存在"));
    }

    /**
     * 装配单个视图（服务器名尽力补齐 —— 缺失不抛错）。
     *
     * @param tenantId 租户
     * @param target   聚合
     * @return 视图
     */
    public TargetView view(long tenantId, DeployTarget target) {
        ServerQueryFacade facade = serverQueryFacadeProvider.getIfAvailable();
        String serverName = facade == null
                ? null
                : facade.findById(tenantId, target.serverId())
                        .map(ServerSnapshot::name)
                        .orElse(null);
        return TargetView.of(
                target,
                environmentQueryService.nameOf(tenantId, target.environmentId()),
                serverName);
    }

    /**
     * 一页目标（{@code degraded} 由 Web 层装配成 {@code degradations}）。
     *
     * @param page     分页结果
     * @param degraded 是否降级（M10 不可用）
     */
    public record TargetPage(PageResult<TargetView> page, boolean degraded) {
    }
}
