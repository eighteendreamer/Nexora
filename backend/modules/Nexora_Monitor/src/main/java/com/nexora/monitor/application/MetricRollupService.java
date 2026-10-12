package com.nexora.monitor.application;

import com.nexora.monitor.domain.model.Granularity;
import com.nexora.monitor.domain.model.MetricBucket;
import com.nexora.monitor.domain.model.MetricKind;
import com.nexora.monitor.domain.model.MetricRollup;
import com.nexora.monitor.domain.model.MetricSample;
import com.nexora.monitor.domain.port.MetricQueryPort;
import com.nexora.monitor.domain.repository.MetricRollupRepository;
import com.nexora.monitor.domain.service.MetricAggregator;
import java.time.Instant;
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

    /** 一轮最多处理多少台服务器（游标分页的批大小）。 */
    private static final int SERVER_BATCH = 50;

    /** 一轮最多处理多少批（防一轮跑太久与下一轮重叠）。 */
    private static final int MAX_SERVER_BATCHES = 40;

    /** 「跨档卷」一次最多枚举多少个坐标。 */
    private static final int KEY_LIMIT = 20000;

    private final MetricQueryPort queryPort;
    private final MetricRollupRepository rollupRepository;

    /**
     * 构造。
     *
     * @param queryPort        指标读取端口（读 M10 的样本）
     * @param rollupRepository 聚合桶仓储
     */
    public MetricRollupService(
            MetricQueryPort queryPort, MetricRollupRepository rollupRepository) {
        this.queryPort = queryPort;
        this.rollupRepository = rollupRepository;
    }

    /**
     * 跑一轮聚合（三档一起算）。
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
        written += aggregateRawToM5(now);
        written += rollUp(Granularity.H1, Granularity.M5, now);
        written += rollUp(Granularity.D1, Granularity.H1, now);
        return written;
    }

    /**
     * 从 M10 的原始样本聚出 {@code M5} 桶。
     *
     * @param now 本轮时刻
     * @return 写入行数
     */
    private int aggregateRawToM5(Instant now) {
        long lastCompleted = Granularity.M5.alignDown(now.getEpochSecond());
        long firstBucket = lastCompleted - (long) LOOKBACK_BUCKETS * Granularity.M5.seconds();
        Instant from = Instant.ofEpochSecond(firstBucket);

        int written = 0;
        long cursor = 0L;
        for (int batch = 0; batch < MAX_SERVER_BATCHES; batch++) {
            List<MetricQueryPort.ServerRef> servers =
                    queryPort.serversWithSamplesBatch(cursor, from, now, SERVER_BATCH);
            if (servers.isEmpty()) {
                break;
            }
            for (MetricQueryPort.ServerRef server : servers) {
                cursor = Math.max(cursor, server.serverId());
                written += aggregateServer(server, firstBucket, lastCompleted);
            }
        }
        return written;
    }

    /**
     * 聚合一台服务器的全部指标。
     *
     * @param server       服务器坐标
     * @param firstBucket  第一个要写的桶（含）
     * @param lastCompleted 最后一个已完成桶（<strong>不含</strong>）
     * @return 写入行数
     */
    private int aggregateServer(
            MetricQueryPort.ServerRef server, long firstBucket, long lastCompleted) {
        int written = 0;
        for (MetricKind kind : MetricKind.values()) {
            Map<String, List<MetricSample>> byDimension =
                    queryPort.rawSamplesByDimension(
                            server.tenantId(),
                            server.serverId(),
                            kind,
                            Instant.ofEpochSecond(firstBucket),
                            Instant.ofEpochSecond(lastCompleted));
            for (Map.Entry<String, List<MetricSample>> entry : byDimension.entrySet()) {
                written += writeBuckets(
                        server, kind, entry.getKey(), firstBucket, lastCompleted, entry.getValue());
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
     * @param server       服务器
     * @param kind         指标
     * @param dimension    维度
     * @param firstBucket  第一个桶（含）
     * @param lastCompleted 最后一个已完成桶（不含）
     * @param samples      窗口内的样本（按时间升序）
     * @return 写入行数
     */
    private int writeBuckets(
            MetricQueryPort.ServerRef server,
            MetricKind kind,
            String dimension,
            long firstBucket,
            long lastCompleted,
            List<MetricSample> samples) {
        // ⚠️ TreeMap：桶必须**按时间升序**写入，便于核对，也让 upsert 的顺序稳定。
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
            rollups.add(new MetricRollup(
                    server.tenantId(), server.serverId(), kind, dimension, Granularity.M5, bucket));
        }
        if (rollups.isEmpty()) {
            return 0;
        }
        rollupRepository.upsertAll(rollups);
        return rollups.size();
    }

    /**
     * 按保留期清理一个档位（{@code §59}）。
     *
     * <p>⚠️ <strong>一个 {@code DELETE}、三次调用</strong>，而不是三份 DDL ——
     * 三档的列完全相同，差别只在 {@code granularity} 与保留期。
     *
     * <p>⚠️ 保留期<strong>将来要走 M04 的租户配置</strong>（{@code 00-scope} D9）——
     * 本阶段由调用方传入缺省值，**尚未按租户生效**（已登记为缺口）。
     *
     * @param granularity 档位
     * @param cutoff      早于此时刻的桶被删除
     * @return 删除的行数
     */
    public int purgeOlderThan(Granularity granularity, Instant cutoff) {
        return rollupRepository.deleteOlderThan(granularity, cutoff);
    }

    /**
     * 把低一档的桶<strong>加权卷</strong>成高一档。
     *
     * @param target 目标档位
     * @param source 源档位（低一档）
     * @param now    本轮时刻
     * @return 写入行数
     */
    private int rollUp(Granularity target, Granularity source, Instant now) {
        long lastCompleted = target.alignDown(now.getEpochSecond());
        long firstBucket = lastCompleted - (long) LOOKBACK_BUCKETS * target.seconds();
        Instant from = Instant.ofEpochSecond(firstBucket);

        List<MetricRollupRepository.RollupKey> keys =
                rollupRepository.findKeysInWindow(source, from, now, KEY_LIMIT);
        if (keys.size() >= KEY_LIMIT) {
            // ⚠️ 截断是**静默**的（结果看起来只是「少了一段」）→ 必须留痕。
            LOG.warn("跨档卷的坐标数达到上限 {}，本轮的 {} 卷 {} 可能不完整", KEY_LIMIT, target, source);
        }
        int written = 0;
        for (MetricRollupRepository.RollupKey key : keys) {
            List<MetricRollup> rollups = new ArrayList<>(LOOKBACK_BUCKETS);
            for (long bucketStart = firstBucket; bucketStart < lastCompleted;
                    bucketStart += target.seconds()) {
                List<MetricBucket> children =
                        rollupRepository.findSeries(
                                key.tenantId(),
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
                        key.tenantId(),
                        key.serverId(),
                        key.kind(),
                        key.dimension(),
                        target,
                        rolled));
            }
            if (!rollups.isEmpty()) {
                rollupRepository.upsertAll(rollups);
                written += rollups.size();
            }
        }
        return written;
    }
}
