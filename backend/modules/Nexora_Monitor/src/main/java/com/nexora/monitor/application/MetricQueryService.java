package com.nexora.monitor.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.monitor.domain.MonitorErrorCode;
import com.nexora.monitor.domain.model.AlertState;
import com.nexora.monitor.domain.model.Granularity;
import com.nexora.monitor.domain.model.MetricBucket;
import com.nexora.monitor.domain.model.MetricKind;
import com.nexora.monitor.domain.model.MetricValue;
import com.nexora.monitor.domain.port.MetricQueryPort;
import com.nexora.monitor.domain.port.ServerDirectoryPort;
import com.nexora.monitor.domain.repository.AlertRepository;
import com.nexora.monitor.domain.repository.MetricRollupRepository;
import com.nexora.monitor.domain.service.GranularitySelector;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * 指标查询服务（{@code 04} §3.1 / §3.2 / §3.3 —— 读路径）。
 *
 * <h2>⚠️ 读路径<u>不</u>写任何东西</h2>
 * <p>聚合由 {@code MetricRollupService} 的后台任务负责 ——
 * 查询<strong>不会顺手补算</strong>（那会让「一次列表查询」变成一次写操作，
 * 且它的耗时不可预测）。
 *
 * <h2>⚠️⚠️ 「窗口内没有数据」<u>不</u>是错误</h2>
 * <p>它返回 {@code points: []} 或 {@code avg: null}，
 * <strong>不报 404</strong>（{@code 04} §4.1 逐字：报 404 会让前端把它当异常）。
 * <p>⚠️ 与它相反的是「<strong>参数本身不合法</strong>」（{@code kind} 未知 /
 * {@code dimension} 不适用 / 同时给了两个互斥参数 / 区间非法）→ 那才是 400。
 * <strong>判据：先问「这是<u>请求</u>的问题，还是<u>世界</u>的状态」。</strong>
 */
@Service
public class MetricQueryService {

    /** 总览页一次最多列多少台服务器。 */
    private static final int OVERVIEW_PAGE_SIZE = 100;

    private final MetricRollupRepository rollupRepository;
    private final MetricQueryPort queryPort;
    private final ServerDirectoryPort serverDirectory;
    private final AlertRepository alertRepository;

    /**
     * 构造。
     *
     * @param rollupRepository 聚合桶仓储（读序列）
     * @param queryPort        指标读取端口（读 M10 的最新样本）
     * @param serverDirectory  服务器目录（总览页的清单）
     * @param alertRepository  告警仓储（总览页的计数）
     */
    public MetricQueryService(
            MetricRollupRepository rollupRepository,
            MetricQueryPort queryPort,
            ServerDirectoryPort serverDirectory,
            AlertRepository alertRepository) {
        this.rollupRepository = rollupRepository;
        this.queryPort = queryPort;
        this.serverDirectory = serverDirectory;
        this.alertRepository = alertRepository;
    }

    /**
     * 查指标序列（{@code 04} §3.1）。
     *
     * @param tenantId    租户标识
     * @param serverId    服务器标识
     * @param kind        指标
     * @param dimension   维度（不需要维度的指标必须传 {@code null} 或空）
     * @param from        起始（含）
     * @param to          结束（不含）
     * @param maxPoints   目标点数上限，可为 {@code null}（与 {@code granularity} 互斥）
     * @param granularity 指定档位，可为 {@code null}（与 {@code maxPoints} 互斥）
     * @return 序列
     * @throws NexoraException 参数本身不合法（→ 400）
     */
    public MetricSeries series(
            long tenantId,
            long serverId,
            MetricKind kind,
            String dimension,
            Instant from,
            Instant to,
            Integer maxPoints,
            Granularity granularity) {
        if (kind == null) {
            throw new NexoraException(MonitorErrorCode.MONITOR_METRIC_QUERY_INVALID, "指标不可为空");
        }
        if (from == null || to == null || !from.isBefore(to)) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_METRIC_QUERY_INVALID, "时间范围非法：起始必须早于结束");
        }
        // ⚠️ 两个互斥参数：同时给会让「服务端到底按哪个选档」没有唯一答案。
        if (maxPoints != null && granularity != null) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_METRIC_QUERY_INVALID,
                    "maxPoints 与 granularity 不能同时给");
        }
        String normalizedDimension = dimension == null ? "" : dimension.trim();
        // ⚠️ 维度与指标必须匹配（两个方向都查）——
        //    「按挂载点」的指标不给维度会得到一个**混了所有挂载点**的曲线（不报错）。
        if (kind.needsDimension() && normalizedDimension.isEmpty()) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_METRIC_QUERY_INVALID,
                    kind + " 必须指定 dimension（挂载点 / 网卡 / 设备）");
        }
        if (!kind.needsDimension() && !normalizedDimension.isEmpty()) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_METRIC_QUERY_INVALID,
                    kind + " 不接受 dimension");
        }
        Granularity selected = granularity != null
                ? granularity
                : GranularitySelector.select(
                        from, to, maxPoints == null ? GranularitySelector.DEFAULT_MAX_POINTS : maxPoints);
        List<MetricBucket> points = rollupRepository.findSeries(
                tenantId, serverId, kind, normalizedDimension, selected, from, to);
        return new MetricSeries(
                kind, kind.unit(), kind.aggregation().name(), selected, points);
    }

    /**
     * 总览（{@code 04} §3.2）。
     *
     * @param tenantId 租户标识
     * @return 服务器卡片 + 告警计数
     */
    public Overview overview(long tenantId) {
        List<ServerDirectoryPort.ServerCard> cards =
                serverDirectory.page(tenantId, 1, OVERVIEW_PAGE_SIZE);
        List<MetricKind> scalarKinds = List.of(MetricKind.values()).stream()
                .filter(kind -> !kind.needsDimension())
                .toList();
        List<ServerCard> servers = new ArrayList<>(cards.size());
        for (ServerDirectoryPort.ServerCard card : cards) {
            Optional<MetricQueryPort.LatestSample> latest =
                    queryPort.latest(tenantId, card.serverId(), scalarKinds);
            servers.add(new ServerCard(
                    card.serverId(),
                    card.name(),
                    card.online(),
                    latest.map(MetricQueryPort.LatestSample::values).orElseGet(Map::of),
                    // ⚠️ sampledAt 是「这份数据有多新」的**唯一**依据 ——
                    //    没有它，「曲线不动」与「数据停了」分不清（04 §3.2）。
                    latest.map(MetricQueryPort.LatestSample::sampledAt).orElse(null)));
        }
        return new Overview(servers, paddedAlertCounts(tenantId));
    }

    /**
     * 某台服务器的最新一份样本（{@code 04} §2.1 端点 3）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 最新样本；<strong>从未采过时为空</strong>（不是错误）
     */
    public Optional<LatestSample> latest(long tenantId, long serverId) {
        return queryPort
                .latest(tenantId, serverId, List.of(MetricKind.values()))
                .map(sample -> new LatestSample(sample.sampledAt(), sample.values()));
    }

    /**
     * 可选的指标清单（{@code 04} §2.1 端点 4）。
     *
     * <p>⚠️ 它必须存在：指标的<strong>取值、单位、聚合方式</strong>是本模块的领域知识
     * （{@code 02} §7.1）。若前端硬编码一份，则<strong>加一个指标要改两处</strong>。
     *
     * @return 全部指标
     */
    public List<MetricKindInfo> metricKinds() {
        return List.of(MetricKind.values()).stream()
                .map(kind -> new MetricKindInfo(
                        kind.code(), kind.unit(), kind.aggregation().name(), kind.needsDimension()))
                .toList();
    }

    /**
     * 告警计数（补零到四个状态）。
     *
     * <p>⚠️ 仓储的 {@code countByState} <strong>只含有数据的状态</strong> ——
     * 而契约（{@code 04} §3.2）的 {@code alertCounts} 是四个键。
     * 补零放在<strong>这一处</strong>，而不是让每个调用方各自记得补。
     *
     * @param tenantId 租户标识
     * @return 四个状态 → 条数
     */
    private Map<AlertState, Long> paddedAlertCounts(long tenantId) {
        Map<AlertState, Long> counts = new EnumMap<>(AlertState.class);
        for (AlertState state : AlertState.values()) {
            counts.put(state, 0L);
        }
        counts.putAll(alertRepository.countByState(tenantId));
        return counts;
    }

    /**
     * 指标序列（{@code 04} §3.1 的响应体）。
     *
     * @param kind        指标
     * @param unit        单位
     * @param aggregation 聚合方式（{@code GAUGE} / {@code COUNTER}）
     * @param granularity ⚠️ <strong>必须回显</strong>：服务端按 {@code maxPoints} 选档，
     *                    客户端要能解释「同样的曲线为什么点数不同」
     * @param points      桶（⚠️ {@code avg} 可为 {@code null} —— 前端画断点，不是 0）
     */
    public record MetricSeries(
            MetricKind kind,
            String unit,
            String aggregation,
            Granularity granularity,
            List<MetricBucket> points) {
    }

    /**
     * 一张服务器卡片（{@code 04} §3.2）。
     *
     * @param serverId  服务器标识
     * @param name      名称
     * @param online    在线状态（<strong>来自 M10</strong>）
     * @param metrics   标量指标 → 读数（⚠️ 可能是「未知」）
     * @param sampledAt 采样时刻（可为 {@code null} —— 从未采过）
     */
    public record ServerCard(
            long serverId,
            String name,
            boolean online,
            Map<MetricKind, MetricValue> metrics,
            Instant sampledAt) {
    }

    /**
     * 总览（{@code 04} §3.2）。
     *
     * @param servers     服务器卡片
     * @param alertCounts 告警计数（<strong>四个键都在</strong>）
     */
    public record Overview(List<ServerCard> servers, Map<AlertState, Long> alertCounts) {
    }

    /**
     * 最新样本（{@code 04} §2.1 端点 3）。
     *
     * @param sampledAt 采样时刻
     * @param metrics   指标 → 读数
     */
    public record LatestSample(Instant sampledAt, Map<MetricKind, MetricValue> metrics) {
    }

    /**
     * 指标元信息（{@code 04} §2.1 端点 4）。
     *
     * @param code           码
     * @param unit           单位
     * @param aggregation    聚合方式
     * @param needsDimension 是否需要维度
     */
    public record MetricKindInfo(String code, String unit, String aggregation, boolean needsDimension) {
    }

    /**
     * 一个「空序列」的便捷构造（测试与空结果用）。
     *
     * @param kind        指标
     * @param granularity 档位
     * @return 空序列
     */
    public static MetricSeries emptySeries(MetricKind kind, Granularity granularity) {
        return new MetricSeries(kind, kind.unit(), kind.aggregation().name(), granularity, List.of());
    }

    /**
     * 默认的展示窗口（{@code §42} 的「过去 24h」）。
     *
     * @param now 当前时刻
     * @return 起始时刻
     */
    public static Instant defaultFrom(Instant now) {
        return now.minus(Duration.ofHours(24));
    }

    /**
     * 一个空的指标映射（供前端在「没有数据」时拿到稳定的形状）。
     *
     * @return 空映射
     */
    public static Map<MetricKind, MetricValue> noMetrics() {
        return new LinkedHashMap<>();
    }
}
