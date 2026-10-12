package com.nexora.server.infrastructure;

import com.nexora.server.api.MetricSampleSnapshot;
import com.nexora.server.api.ServerQueryFacade;
import com.nexora.server.api.ServerSnapshot;
import com.nexora.server.application.query.ServerQuery;
import com.nexora.server.domain.model.Server;
import com.nexora.server.domain.repository.ServerMetricSampleRepository;
import com.nexora.server.domain.repository.ServerRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * {@link ServerQueryFacade} 的实现（在基础设施层）。
 *
 * <p>它只做一件事：把领域对象<strong>翻译</strong>成对外快照。
 *
 * <h2>⚠️ 翻译时<u>刻意丢掉</u>的东西</h2>
 * <table border="1">
 *   <caption>领域对象有、快照没有的字段</caption>
 *   <tr><th>字段</th><th>为什么不给</th></tr>
 *   <tr><td>{@code osInfo}</td><td>它是 M10 的**观测缓存**，消费方应当自己采</td></tr>
 *   <tr><td>{@code hostKey}</td><td>它是 M10 的**连接信任状态**，消费方不参与主机密钥校验</td></tr>
 *   <tr><td>{@code createdBy} / {@code updatedBy}</td><td>审计字段，与跨模块用途无关</td></tr>
 * </table>
 *
 * <p>判据：<em>对外快照只给「消费方需要且有权知道」的字段。</em>
 * 把领域对象整个暴露出去（哪怕类型是新的）等于让消费方依赖 M10 的内部形状。
 */
@Component
public class ServerQueryFacadeImpl implements ServerQueryFacade {

    private final ServerRepository serverRepository;
    private final ServerMetricSampleRepository metricSampleRepository;

    /**
     * 构造。
     *
     * @param serverRepository       服务器仓储
     * @param metricSampleRepository 指标样本仓储（**只读**：本门面不提供任何写入）
     */
    public ServerQueryFacadeImpl(
            ServerRepository serverRepository,
            ServerMetricSampleRepository metricSampleRepository) {
        this.serverRepository = serverRepository;
        this.metricSampleRepository = metricSampleRepository;
    }

    @Override
    public Optional<ServerSnapshot> findById(long tenantId, long serverId) {
        return serverRepository.findById(tenantId, serverId).map(ServerQueryFacadeImpl::toSnapshot);
    }

    @Override
    public List<ServerSnapshot> findByIds(long tenantId, Collection<Long> serverIds) {
        return serverRepository.findAllByIds(tenantId, serverIds).stream()
                .map(ServerQueryFacadeImpl::toSnapshot)
                .toList();
    }

    @Override
    public long countByTenant(long tenantId) {
        return serverRepository.countByTenant(tenantId);
    }

    @Override
    public List<Long> serverIdsWithSamples(long tenantId, Instant from, Instant to) {
        return metricSampleRepository.findServerIdsWithSamples(tenantId, from, to);
    }

    @Override
    public List<MetricSampleSnapshot> metricSamples(
            long tenantId, long serverId, Instant from, Instant to, int limit) {
        return metricSampleRepository.findRange(tenantId, serverId, from, to, limit).stream()
                .map(ServerQueryFacadeImpl::toApiSnapshot)
                .toList();
    }

    /**
     * 内部读模型 → 对外快照。
     *
     * <p>⚠️ <strong>逐字段搬运，不做任何「默认值」转换</strong> ——
     * {@code null} 必须原样传出去（{@code MetricSampleSnapshot} 的类注释）。
     *
     * @param view 内部读模型
     * @return 对外快照
     */
    private static MetricSampleSnapshot toApiSnapshot(
            ServerMetricSampleRepository.MetricSampleView view) {
        return new MetricSampleSnapshot(
                view.sampledAt(),
                view.cpuUsagePct(),
                view.load1(),
                view.load5(),
                view.load15(),
                view.memTotalKb(),
                view.memAvailableKb(),
                view.swapTotalKb(),
                view.swapFreeKb(),
                view.diskJson(),
                view.diskIoJson(),
                view.netJson(),
                view.uptimeSeconds(),
                view.tcpEstablished(),
                view.procRunning(),
                view.procTotal());
    }

    @Override
    public Optional<MetricSampleSnapshot> latestSample(long tenantId, long serverId) {
        // ⚠️ 复用既有的仓储方法，不新写一份「按 sampled_at 倒序取一条」的 SQL ——
        //    同一规则只能有一个可信实现。
        return metricSampleRepository
                .findLatest(tenantId, serverId)
                .map(ServerQueryFacadeImpl::toApiSnapshot);
    }

    @Override
    public List<ServerSnapshot> findPage(long tenantId, int pageNumber, int pageSize) {
        // ⚠️ 复用既有的分页查询（`ServerQuery` 是 M10 的内部类型，**不外泄**）——
        //    不新写一份「按租户分页查服务器」的 SQL。
        return serverRepository
                .list(new ServerQuery(tenantId, pageNumber, pageSize, null, null, null, null, null))
                .items()
                .stream()
                .map(ServerQueryFacadeImpl::toSnapshot)
                .toList();
    }

    @Override
    public boolean isOnline(long tenantId, long serverId) {
        // ⚠️ 走 findById 而不是「读 status 再比较」——
        //    让「什么算在线」只有一处实现（ServerSnapshot.isOnline）
        return serverRepository.findById(tenantId, serverId)
                .map(server -> server.onlineStatus().isProbed()
                        && server.onlineStatus().name().equals("ONLINE"))
                .orElse(false);
    }

    /**
     * 领域对象 → 对外快照。
     *
     * @param server 服务器
     * @return 快照
     */
    private static ServerSnapshot toSnapshot(Server server) {
        return new ServerSnapshot(
                server.id() == null ? 0L : server.id(),
                server.tenantId(),
                server.name().value(),
                server.host().value(),
                server.port().value(),
                server.sshUser().value(),
                server.environment().name(),
                server.onlineStatus().name(),
                server.groupId(),
                server.credentialId(),
                server.hasCredential());
    }
}
