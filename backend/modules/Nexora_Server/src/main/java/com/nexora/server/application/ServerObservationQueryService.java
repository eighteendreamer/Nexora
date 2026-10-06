package com.nexora.server.application;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.server.domain.repository.ServerCommandLogRepository;
import com.nexora.server.domain.repository.ServerMetricSampleRepository;
import com.nexora.server.domain.repository.ServerPortRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 服务器的「观测数据」查询服务（端口 / 指标 / 命令历史）。
 *
 * <h2>⚠️ 为什么这三者合成一个服务</h2>
 * <p>它们的读模型来自<strong>仓储的读模型</strong>
 * （{@code PortView} / {@code MetricSampleView} / {@code CommandLogView}），
 * 而不需要装配（没有「分组名」这类跨表字段）。
 * <p>因此它们的查询逻辑<strong>只有一句</strong>：查 + 返回。
 * 拆成三个类会让每个类只有 10 行 —— 而它们的<strong>共同点</strong>
 * （都是「某台服务器的观测数据」）会消失。
 *
 * <h2>⚠️ 指标查询的时间窗<u>必须有上限</u></h2>
 * <p>样本只保留 <strong>7 天</strong>（{@code 03-database-design.md} §3.6）——
 * 因此查询窗口超过 7 天<strong>没有意义</strong>（查不到更早的），
 * 而<strong>不设上限会让「查一年」变成一个扫描全表的请求</strong>。
 */
@Service("serverObservationQueryService")
public class ServerObservationQueryService {

    /** 指标查询窗口的上限（与保留期一致）。 */
    public static final Duration MAX_METRIC_WINDOW = Duration.ofDays(7);

    /** 单次指标查询返回的最大点数。 */
    public static final int MAX_METRIC_POINTS = 2000;

    private final ServerAccessGuard guard;
    private final ServerPortRepository portRepository;
    private final ServerMetricSampleRepository metricRepository;
    private final ServerCommandLogRepository commandLogRepository;

    /**
     * 构造。
     *
     * @param guard                访问守卫
     * @param portRepository       端口仓储
     * @param metricRepository     指标仓储
     * @param commandLogRepository 命令日志仓储
     */
    public ServerObservationQueryService(
            ServerAccessGuard guard,
            ServerPortRepository portRepository,
            ServerMetricSampleRepository metricRepository,
            ServerCommandLogRepository commandLogRepository) {
        this.guard = guard;
        this.portRepository = portRepository;
        this.metricRepository = metricRepository;
        this.commandLogRepository = commandLogRepository;
    }

    /**
     * 查某服务器的监听端口。
     *
     * @param serverId 服务器标识
     * @return 端口列表
     */
    @Transactional(readOnly = true)
    public List<ServerPortRepository.PortView> ports(long serverId) {
        long tenantId = guard.tenantId();
        guard.requireServer(serverId);
        return portRepository.findByServerId(tenantId, serverId);
    }

    /**
     * 查某服务器最近一条指标样本（详情页用）。
     *
     * @param serverId 服务器标识
     * @return 样本，从未采集过时为空
     */
    @Transactional(readOnly = true)
    public java.util.Optional<ServerMetricSampleRepository.MetricSampleView> latestMetrics(long serverId) {
        long tenantId = guard.tenantId();
        guard.requireServer(serverId);
        return metricRepository.findLatest(tenantId, serverId);
    }

    /**
     * 查某服务器在时间窗内的指标样本（曲线用）。
     *
     * <p>⚠️ 窗口超过 {@link #MAX_METRIC_WINDOW} 时<strong>夹紧到上限</strong>，
     * 而不是拒绝 —— 夹紧让「查一年」返回「最近 7 天」，
     * 而拒绝会让用户看到一个 400 却不知道上限是多少。
     *
     * @param serverId 服务器标识
     * @param from     起始时间
     * @param to       结束时间
     * @return 样本列表（按时间升序）
     */
    @Transactional(readOnly = true)
    public List<ServerMetricSampleRepository.MetricSampleView> metrics(
            long serverId, Instant from, Instant to) {
        long tenantId = guard.tenantId();
        guard.requireServer(serverId);
        Instant effectiveFrom = from;
        if (effectiveFrom.isBefore(to.minus(MAX_METRIC_WINDOW))) {
            effectiveFrom = to.minus(MAX_METRIC_WINDOW);
        }
        return metricRepository.findRange(
                tenantId, serverId, effectiveFrom, to, MAX_METRIC_POINTS);
    }

    /**
     * 查某服务器的命令历史（**倒序，最近的在前**）。
     *
     * <p>⚠️ 返回的 {@code CommandLogView} <strong>不含命令全文</strong>
     * （只有 SHA-256 与脱敏摘要）—— 那是库层的约束，不是本服务的处理。
     *
     * @param serverId   服务器标识
     * @param pageNumber 页码（从 1 开始）
     * @param pageSize   每页条数
     * @return 分页结果
     */
    @Transactional(readOnly = true)
    public PageSlice<ServerCommandLogRepository.CommandLogView> commandHistory(
            long serverId, int pageNumber, int pageSize) {
        long tenantId = guard.tenantId();
        guard.requireServer(serverId);
        int effectivePage = Math.max(1, pageNumber);
        int effectiveSize = Math.min(Math.max(1, pageSize), 100);
        long total = commandLogRepository.countByServerId(tenantId, serverId);
        List<ServerCommandLogRepository.CommandLogView> items = commandLogRepository.findByServerId(
                tenantId, serverId, (effectivePage - 1) * effectiveSize, effectiveSize);
        return new PageSlice<>(items, total, effectivePage, effectiveSize);
    }
}
