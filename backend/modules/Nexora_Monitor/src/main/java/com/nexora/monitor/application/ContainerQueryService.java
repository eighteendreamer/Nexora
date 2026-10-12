package com.nexora.monitor.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.tenant.TenantContext;
import com.nexora.monitor.domain.MonitorErrorCode;
import com.nexora.monitor.domain.model.ContainerMetric;
import com.nexora.monitor.domain.port.ContainerMetricPort;
import com.nexora.monitor.domain.port.ServerDirectoryPort;
import com.nexora.monitor.infrastructure.MonitorSettings;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 容器指标查询（{@code 04-api-contract} §2.6，{@code 00-scope} D5 落地）。
 *
 * <h2>⚠️ 它与「指标查询」的差别：<u>实时读数</u>，不落库</h2>
 * <p>服务端指标有历史（M10 采 → 本模块聚合 → 查询画曲线）；
 * 容器指标<strong>不存</strong>（{@code §59} 的保留期不覆盖它）——
 * 每次查询<strong>实时</strong>去目标机的 cAdvisor 抓，页面刷新即最新。
 *
 * <h2>⚠️⚠️ 「采不到」是<u>降级</u>，不是错误</h2>
 * <p>没人部署 cAdvisor 是<strong>完全正常的状态</strong> ——
 * 此时返回 <strong>200 + 空列表 + 一条 {@link Degradation}</strong>
 * （平台既有机制：{@code Result.success(data, degradations)}，
 * 与 M06/M07 的「依赖模块不可用」同一手法）。
 * <ul>
 *   <li>⚠️ 若报 4xx/5xx，页面上「未部署 cAdvisor」与「接口坏了」<strong>无法区分</strong>；</li>
 *   <li>⚠️ 降级用 <strong>{@code impact}</strong>（稳定标识）而不是文案做判定 ——
 *       文案会随润色变化（{@code Degradation} 的类注释逐字如此）；</li>
 *   <li>⚠️ <strong>「服务器不存在」不是降级而是 404</strong> ——
 *       它是<strong>请求的问题</strong>（id 不存在），不是<strong>世界的状态</strong>
 *       （{@code MEMORY.md} 4.5 的判据）。</li>
 * </ul>
 */
@Service
public class ContainerQueryService {

    private static final Logger LOG = LoggerFactory.getLogger(ContainerQueryService.class);

    /** 降级记录里的依赖标识（稳定，不随文案变）。 */
    static final String CADVISOR_DEPENDENCY = "cadvisor";

    /** 降级记录里的影响标识（前端按它决定提示形态）。 */
    static final String CADVISOR_UNAVAILABLE_IMPACT = "MONITOR_CADVISOR_UNAVAILABLE";

    private final ServerDirectoryPort serverDirectory;

    private final ContainerMetricPort containerMetricPort;

    private final MonitorSettings settings;

    /**
     * 构造。
     *
     * @param serverDirectory   服务器目录（取 host）
     * @param containerMetricPort 容器指标数据源（cAdvisor）
     * @param settings          配置读取（cAdvisor 端口）
     */
    public ContainerQueryService(
            ServerDirectoryPort serverDirectory,
            ContainerMetricPort containerMetricPort,
            MonitorSettings settings) {
        this.serverDirectory = serverDirectory;
        this.containerMetricPort = containerMetricPort;
        this.settings = settings;
    }

    /**
     * 查一台服务器的容器指标。
     *
     * @param serverId 服务器标识
     * @return 容器列表 + 降级记录（cAdvisor 不可达时非空）
     * @throws NexoraException 服务器不存在或不属于本租户（404）
     */
    public ContainerView query(long serverId) {
        long tenantId = TenantContext.requireId();
        ServerDirectoryPort.ServerAddress server = serverDirectory
                .find(tenantId, serverId)
                .orElseThrow(() -> new NexoraException(
                        MonitorErrorCode.MONITOR_SERVER_NOT_FOUND, "服务器不存在：" + serverId));
        int port = settings.cadvisorPort(tenantId);
        ContainerMetricPort.Snapshot snapshot = containerMetricPort.fetch(
                new ContainerMetricPort.Endpoint(server.host(), port));
        if (snapshot.available()) {
            return new ContainerView(snapshot.containers(), List.of());
        }
        LOG.warn("M12 容器指标不可达（serverId={}, host={}, 原因={}）",
                serverId, server.host(), snapshot.failureReason());
        return new ContainerView(List.of(), List.of(Degradation.of(
                CADVISOR_DEPENDENCY,
                CADVISOR_UNAVAILABLE_IMPACT,
                "在服务器「" + server.name() + "」上读取 cAdvisor 失败（" + snapshot.failureReason()
                        + "）—— 请确认该机器已部署 cAdvisor 且端口可访问")));
    }

    /**
     * 查询结果。
     *
     * @param containers    容器指标（不可达时为空列表）
     * @param degradations  降级记录（可达时为空列表）
     */
    public record ContainerView(List<ContainerMetric> containers, List<Degradation> degradations) {
    }
}
