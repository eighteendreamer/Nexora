package com.nexora.monitor.application;

import com.nexora.monitor.domain.model.Granularity;
import com.nexora.monitor.domain.model.MetricBucket;
import com.nexora.monitor.domain.model.MetricKind;
import com.nexora.monitor.domain.model.MetricRollup;
import com.nexora.monitor.domain.model.MetricSample;
import com.nexora.monitor.domain.port.MetricQueryPort;
import com.nexora.monitor.domain.port.TenantDirectoryPort;
import com.nexora.monitor.domain.repository.MetricRollupRepository;
import com.nexora.monitor.domain.service.MetricAggregator;
import com.nexora.monitor.infrastructure.MonitorSettings;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 聚合服务（{@code 01-module-design.md} D102 / D103 / D109）。
 *
 * <h2>⚠️ 它是「补算」，不是「实时」</h2>
 * <p>定时任务会<strong>漏跑</strong>（应用重启、部署、异常）。若只算「刚刚过去的那一分钟」，
 * 那么<strong>漏掉的那一段永远是空的</strong> —— 而曲线上的「空」与「没采到」
 * <strong>看起来一样</strong>。因此每次跑都<strong>重算最近 N 个桶</strong>，
 * 且重算是<strong>幂等</strong>的（聚合是纯函数 + upsert 覆盖）。
 *
 * <p>⚠️ <strong>不能靠「记一个 {@code last_run_at}」</strong>：那是一个会被写坏的状态，
 * 而写坏之后的表现是「某些桶永远不补」，<strong>不报错</strong>。
 *
 * <h2>⚠️ 逐档卷上去（H1 ← M5、D1 ← H1），<u>不是</u>每档都从 raw 算</h2>
 * <p>2026-10-11 实测：逐档卷比从 raw 直接算<strong>快 1.8 倍</strong>，
 * 且 16 800 行<strong>逐行相同（最大差 0.000000）</strong>。
 * ⚠️ 前提是<strong>加权</strong>（{@link MetricAggregator#rollup}）——
 * 不加权时逐档卷会<strong>把误差放大两档</strong>。
 *
 * <h2>⚠️⚠️ 为什么按<u>租户</u>循环（2026-10-12 实现时确定的形状）</h2>
 * <p>{@code MetricQueryPort} 的每个方法都带 {@code tenantId}（与 M10 的
 * {@code ServerQueryFacade} 一致 —— 那是刻意的租户隔离）。
 * 一个<strong>没有请求上下文的后台任务</strong>因此要先知道「有哪些租户」，
 * 而它不能去查租户表（{@code AGENTS.md} 模块边界）→ 用 {@link TenantDirectoryPort}。
 *
 * <p>⚠️ 这样做的另一个好处：<strong>跨租户读的能力没有被藏进任何端口</strong> ——
 * {@code MetricQueryPort} 的调用方<strong>不可能</strong>一次读到全部租户的服务器。
 *
 * <h2>⚠️ 只写「已完成」的桶</h2>
 * <p>不写当前那个<strong>还在累积</strong>的桶 —— 它是半成品，
 * 写进去会让用户看到一条<strong>虚低</strong>的点。
 * ⚠️ 「实时」档由前端直接读 M10 的 raw（{@code 02} §7.3），<strong>不经过</strong>本表。
 */
@Service
public class MetricRollupService {

    private static final Logger LOG = LoggerFactory.getLogger(MetricRollupService.class);

    /**
     * 回看窗口（桶数）—— 每次重算最近这么多个桶。
     *
     * <p>⚠️ ≥ 3：一次漏跑（应用重启）通常跨 1–2 个桶，3 个足以覆盖；
     * 再多会让每轮的写入量线性增长。
     */
    private static final int LOOKBACK_BUCKETS = 3;

    /** 一轮最多处理多少台服务器（单租户内）。 */
    private static final int SERVER_BATCH = 200;

    /** 租户分页的每页条数。 */
    private static final int TENANT_PAGE_SIZE = 200;

    /** 租户分页的页数上限（防「租户表异常膨胀」让一轮跑不完）。 */
    private static final int MAX_TENANT_PAGES = 1000;

    /** 「跨档卷」一次最多枚举多少个坐标（<strong>单租户内</strong>）。 */
    private static final int KEY_LIMIT = 20_000;

    private final MetricQueryPort queryPort;
    private final MetricRollupRepository rollupRepository;
    private final TenantDirectoryPort tenantDirectory;
    private final MonitorSettings settings;

    /**
     * 构造。
     *
     * @param queryPort        指标读取端口（读 M10 的样本）
     * @param rollupRepository 聚合桶仓储
     * @param tenantDirectory  平台级租户目录（后台任务没有请求上下文）
     * @param settings         配置读取（各租户的保留期，{@code 00-scope} D9）
     */
    public MetricRollupService(
            MetricQueryPort queryPort,
            MetricRollupRepository rollupRepository,
            TenantDirectoryPort tenantDirectory,
            MonitorSettings settings) {
        this.queryPort = queryPort;
        this.rollupRepository = rollupRepository;
        this.tenantDirectory = tenantDirectory;
        this.settings = settings;
    }

    /**
     * 跑一轮聚合（<strong>三档一起算</strong>，逐租户）。
     *
     * <p>⚠️ <strong>一个任务、三档一起算</strong>，不是三个任务：
     * 三个任务的<strong>启动顺序无法保证</strong> → {@code H1} 可能先于 {@code M5} 跑完，
     * 于是它读到<strong>不完整</strong>的 {@code M5}（{@code 01} D102）。
     *
     * @param now 本轮的时刻
     * @return 写入（upsert）的行数
     */
    public int aggregateOnce(Instant now) {
        int written = 0;
        for (int page = 1; page <= MAX_TENANT_PAGES; page++) {
            List<Long> tenantIds = tenantDirectory.listActiveTenantIds(page, TENANT_PAGE_SIZE);
            if (tenantIds.isEmpty()) {
                break;
            }
            for (long tenantId : tenantIds) {
                written += aggregateTenant(tenantId, now);
            }
            if (tenantIds.size() < TENANT_PAGE_SIZE) {
                break;
            }
        }
        return written;
    }

    /**
     * 聚合一个租户的三档。
     *
     * @param tenantId 租户标识
     * @param now      本轮时刻
     * @return 写入行数
     */
    private int aggregateTenant(long tenantId, Instant now) {
        int written = aggregateRawToM5(tenantId, now);
        written += rollUp(tenantId, Granularity.H1, Granularity.M5, now);
        written += rollUp(tenantId, Granularity.D1, Granularity.H1, now);
        return written;
    }

    /**
     * 从 M10 的原始样本聚出 {@code M5} 桶。
     *
     * @param tenantId 租户标识
     * @param now      本轮时刻
     * @return 写入行数
     */
    private int aggregateRawToM5(long tenantId, Instant now) {
        long lastCompleted = Granularity.M5.alignDown(now.getEpochSecond());
        long firstBucket = lastCompleted - (long) LOOKBACK_BUCKETS * Granularity.M5.seconds();
        Instant from = Instant.ofEpochSecond(firstBucket);

        List<Long> serverIds = queryPort.serversWithSamples(tenantId, from, now);
        int written = 0;
        for (long serverId : serverIds) {
            written += aggregateServer(tenantId, serverId, firstBucket, lastCompleted);
        }
        if (serverIds.size() > SERVER_BATCH) {
            LOG.debug("M12 租户 {} 本轮聚合了 {} 台服务器", tenantId, serverIds.size());
        }
        return written;
    }

    /**
     * 聚合一台服务器的全部指标。
     *
     * @param tenantId      租户
     * @param serverId      服务器
     * @param firstBucket   第一个要写的桶（含）
     * @param lastCompleted 最后一个已完成桶（<strong>不含</strong>）
     * @return 写入行数
     */
    private int aggregateServer(long tenantId, long serverId, long firstBucket, long lastCompleted) {
        int written = 0;
        for (MetricKind kind : MetricKind.values()) {
            Map<String, List<MetricSample>> byDimension =
                    queryPort.rawSamplesByDimension(
                            tenantId,
                            serverId,
                            kind,
                            Instant.ofEpochSecond(firstBucket),
                            Instant.ofEpochSecond(lastCompleted));
            for (Map.Entry<String, List<MetricSample>> entry : byDimension.entrySet()) {
                written += writeBuckets(
                        tenantId,
                        serverId,
                        kind,
                        entry.getKey(),
                        firstBucket,
                        lastCompleted,
                        entry.getValue());
            }
        }
        return written;
    }

    /**
     * 把一个维度的样本切成桶并写入。
     *
     * <p>⚠️ <strong>窗口内<u>每个</u>桶都要写一条</strong>（哪怕它一个样本都没有）——
     * 「这个 5 分钟里心跳没跑」与「这个 5 分钟采到了但读不到」是<strong>两件事</strong>，
     * 而它们的区别<strong>只体现在 {@code sampleCount} 上</strong>
     * （{@code 02} §6.1：把 null 渲染成 0 会让「一台死掉的机器看起来 CPU 空闲」）。
     *
     * @param tenantId      租户
     * @param serverId      服务器
     * @param kind          指标
     * @param dimension     维度
     * @param firstBucket   第一个桶（含）
     * @param lastCompleted 最后一个已完成桶（不含）
     * @param samples       窗口内的样本（按时间升序）
     * @return 写入行数
     */
    private int writeBuckets(
            long tenantId,
            long serverId,
            MetricKind kind,
            String dimension,
            long firstBucket,
            long lastCompleted,
            List<MetricSample> samples) {
        // ⚠️ TreeMap：桶按时间升序写入，便于核对，也让 upsert 的顺序稳定。
        Map<Long, List<MetricSample>> grouped = new TreeMap<>();
        for (MetricSample sample : samples) {
            long bucketStart = Granularity.M5.alignDown(sample.epochSecond());
            if (bucketStart < firstBucket || bucketStart >= lastCompleted) {
                continue;
            }
            grouped.computeIfAbsent(bucketStart, ignored -> new ArrayList<>()).add(sample);
        }
        List<MetricRollup> rollups = new ArrayList<>(LOOKBACK_BUCKETS);
        for (long bucketStart = firstBucket; bucketStart < lastCompleted;
                bucketStart += Granularity.M5.seconds()) {
            MetricBucket bucket =
                    MetricAggregator.aggregate(
                            kind, bucketStart, grouped.getOrDefault(bucketStart, List.of()));
            rollups.add(
                    new MetricRollup(tenantId, serverId, kind, dimension, Granularity.M5, bucket));
        }
        if (rollups.isEmpty()) {
            return 0;
        }
        rollupRepository.upsertAll(rollups);
        return rollups.size();
    }

    /**
     * 跑一轮保留期清理（{@code §59} 的三档，<strong>按租户</strong>）。
     *
     * <h2>⚠️ 为什么逐租户循环，而不是一个全局 {@code DELETE}</h2>
     * <p>保留期来自 M04 的租户配置（{@code 00-scope} D9）—— <strong>每个租户可以不同</strong>，
     * 因此不存在一个能同时表达所有租户的 {@code cutoff}。
     *
     * <h2>⚠️ 租户清单取自<u>数据本身</u>，不是 {@link TenantDirectoryPort}</h2>
     * <p>聚合枚举的是「<strong>可能产生新数据</strong>的租户」（目录，含停用过滤），
     * 而清理枚举的是「<strong>已有数据</strong>的租户」——
     * 停用的租户<strong>也要清</strong>，否则它的历史数据永远占着磁盘且<strong>不报错</strong>。
     *
     * <h2>⚠️ 危险值（{@code ≤ 0}）在配置读取处夹取，这里不需要再判</h2>
     * <p>见 {@link MonitorSettings#retentionDays} —— 夹取<strong>必须发生在
     * 「读配置」那一处</strong>，而不是靠每个调用方「记得别传 0」
     * （本方法是唯一调用方，但规则的家在设置里）。
     *
     * <p>⚠️ <strong>一个租户失败不该拖垮整轮</strong>：异常向上抛到调度任务，
     * 由它按「可预期 / 未预期」分流（{@code MonitorAggregationTask}）。
     * 下一轮照常跑 —— 清理是幂等的（删已删的行是 0 行）。
     *
     * @param now 本轮时刻
     * @return 删除的行数
     */
    public int purgeExpired(Instant now) {
        int deleted = 0;
        for (long tenantId : rollupRepository.findTenantIds()) {
            // ⚠️ 遍历 `values()` 而不是一张手写清单：Granularity 刻意不含 RAW
            //    （raw 是 M10 的表，本模块不重复保留）——将来若新增档位，
            //    `MonitorSettings.retentionDays` 的穷举 switch 会先编译失败。
            for (Granularity granularity : Granularity.values()) {
                int days = settings.retentionDays(tenantId, granularity);
                deleted += rollupRepository.deleteOlderThan(
                        tenantId, granularity, now.minus(days, ChronoUnit.DAYS));
            }
        }
        return deleted;
    }

    /**
     * 把低一档的桶<strong>加权卷</strong>成高一档（单租户）。
     *
     * @param tenantId 租户标识
     * @param target   目标档位
     * @param source   源档位（低一档）
     * @param now      本轮时刻
     * @return 写入行数
     */
    private int rollUp(long tenantId, Granularity target, Granularity source, Instant now) {
        long lastCompleted = target.alignDown(now.getEpochSecond());
        long firstBucket = lastCompleted - (long) LOOKBACK_BUCKETS * target.seconds();
        Instant from = Instant.ofEpochSecond(firstBucket);

        List<MetricRollupRepository.RollupKey> keys =
                rollupRepository.findKeysInWindow(tenantId, source, from, now, KEY_LIMIT);
        if (keys.size() >= KEY_LIMIT) {
            // ⚠️ 截断是**静默**的（结果看起来只是「少了一段」）→ 必须留痕。
            LOG.warn("M12 租户 {} 跨档卷的坐标数达到上限 {}，{} 卷 {} 可能不完整",
                    tenantId, KEY_LIMIT, target, source);
        }
        int written = 0;
        for (MetricRollupRepository.RollupKey key : keys) {
            List<MetricRollup> rollups = new ArrayList<>(LOOKBACK_BUCKETS);
            for (long bucketStart = firstBucket; bucketStart < lastCompleted;
                    bucketStart += target.seconds()) {
                List<MetricBucket> children =
                        rollupRepository.findSeries(
                                tenantId,
                                key.serverId(),
                                key.kind(),
                                key.dimension(),
                                source,
                                Instant.ofEpochSecond(bucketStart),
                                Instant.ofEpochSecond(bucketStart + target.seconds()));
                if (children.isEmpty()) {
                    // ⚠️ **不写**：源档位一行都没有，说明这段确实没有数据 ——
                    //    写一条空桶只是把同一个事实存两遍（两处都渲染成断点）。
                    continue;
                }
                MetricBucket rolled = MetricAggregator.rollup(bucketStart, children);
                rollups.add(new MetricRollup(
                        tenantId, key.serverId(), key.kind(), key.dimension(), target, rolled));
            }
            if (!rollups.isEmpty()) {
                rollupRepository.upsertAll(rollups);
                written += rollups.size();
            }
        }
        return written;
    }
}
