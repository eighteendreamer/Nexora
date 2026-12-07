package com.nexora.monitor.domain.repository;

import com.nexora.monitor.domain.model.Granularity;
import com.nexora.monitor.domain.model.MetricBucket;
import com.nexora.monitor.domain.model.MetricKind;
import com.nexora.monitor.domain.model.MetricRollup;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 聚合桶仓储（{@code 01-module-design.md} D103 / D109）。
 *
 * <h2>⚠️⚠️ 写入是<u>幂等 upsert</u>，不是 insert</h2>
 * <p>唯一键 {@code (server_id, metric_kind, granularity, dimension, bucket_start)}
 * <strong>同时防两件事</strong>：聚合任务重跑、两个实例同时跑。
 * ⚠️ <strong>判据：幂等靠「唯一约束 + upsert」，不靠「只跑一次」</strong>
 * （{@code MEMORY.md} 4.15 的同族）。
 *
 * <h2>⚠️ 没有单条 upsert</h2>
 * <p>聚合是<strong>批量</strong>的（一个窗口里有很多桶）——
 * 逐条 upsert 会让「稳态 10.6 ms」变成 N 次往返。
 */
public interface MetricRollupRepository {

    /**
     * 批量幂等 upsert。
     *
     * <p>⚠️ 重复执行<strong>必须</strong>得到同一个结果 ——
     * 它由「聚合是纯函数」+「upsert 覆盖」共同保证（D103）。
     *
     * @param rollups 桶（空集合是合法的空操作）
     */
    void upsertAll(Collection<MetricRollup> rollups);

    /**
     * 查某个（服务器 × 指标 × 维度 × 档位）在时间范围内的序列。
     *
     * @param tenantId    租户标识
     * @param serverId    服务器标识
     * @param kind        指标
     * @param dimension   细分（无维度时传 {@code ""}，<strong>不要传 {@code null}</strong>）
     * @param granularity 档位
     * @param from        起始（含）
     * @param to          结束（不含）
     * @return 按桶起点升序的桶
     */
    List<MetricBucket> findSeries(
            long tenantId,
            long serverId,
            MetricKind kind,
            String dimension,
            Granularity granularity,
            Instant from,
            Instant to);

    /**
     * 查某个指标在最近一个窗口内的<strong>最新桶</strong>（总览页用）。
     *
     * <p>⚠️ 总览要的是「现在多少」，而聚合有延迟（最多一个桶宽）——
     * 因此它返回的是<strong>最近一个非空桶</strong>，而不是「当前时刻的桶」。
     *
     * @param tenantId    租户标识
     * @param serverId    服务器标识
     * @param kind        指标
     * @param granularity 档位
     * @param since       只看这个时刻之后的桶
     * @return 最新的非空桶；没有时为空
     */
    java.util.Optional<MetricBucket> findLatest(
            long tenantId, long serverId, MetricKind kind, Granularity granularity, Instant since);

    /**
     * 按维度查某个指标在最近窗口内各维度的<strong>最新非空桶</strong>（多维指标告警求值用）。
     *
     * @param tenantId    租户标识
     * @param serverId    服务器标识
     * @param kind        指标（通常为需要维度的指标，如磁盘/网卡/IO）
     * @param granularity 档位
     * @param since       只看这个时刻之后的桶
     * @return 维度 → 最新非空桶（按维度升序；无数据时为空 Map）
     */
    default Map<String, MetricBucket> findLatestByDimension(
            long tenantId, long serverId, MetricKind kind, Granularity granularity, Instant since) {
        return Map.of();
    }

    /**
     * 某个指标已经出现过的 {@code dimension} 取值（供前端下拉）。
     *
     * <p>⚠️ 现有契约（{@code 04} §3.1）<strong>没有</strong>一个「列出维度」的端点 ——
     * 而 {@code dimension} 是查询参数，前端需要它才能给用户选。
     * → 本方法先备着，**缺口已登记**（{@code 00-scope} §9.1）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @param kind     指标
     * @return 维度取值（升序）
     */
    List<String> findDimensions(long tenantId, long serverId, MetricKind kind);

    /**
     * 列出某个档位在时间窗口内<strong>存在桶</strong>的所有坐标（<strong>单租户内</strong>）。
     *
     * <p>⚠️ 它是「跨档卷上去」的<strong>枚举入口</strong>（{@code 01} D103）——
     * 没有它就无法回答「要把哪些格子卷上去」。
     *
     * <p>⚠️ <strong>它带 {@code tenantId}</strong>：跨租户的枚举由调用方
     * （{@code MetricRollupService}）逐租户完成 —— 与 {@code MetricQueryPort} 同一条判据
     * （「跨租户读的能力不藏进任何仓储/端口」）。
     *
     * <p>⚠️ 用 {@code limit} 而不是游标分页：坐标的基数是有界的
     * （服务器数 × 指标数 × 维度数），而<strong>复合游标的分页条件很容易写错，
     * 写错的表现是「漏掉一批」</strong>（不报错）。截断时由调用方记 WARN。
     *
     * @param tenantId    租户标识
     * @param granularity 档位
     * @param from        起始（含）
     * @param to          结束（不含）
     * @param limit       上限
     * @return 坐标（按服务器 / 指标 / 维度 升序）
     */
    List<RollupKey> findKeysInWindow(
            long tenantId, Granularity granularity, Instant from, Instant to, int limit);

    /**
     * 一个聚合桶的坐标（{@link #findKeysInWindow} 的返回类型）。
     *
     * <p>⚠️ <strong>不带 {@code tenantId}</strong> —— 查询本身是单租户的，
     * 把一个已知常量塞进每一行只会让人误以为结果可能跨租户。
     *
     * @param serverId  服务器标识
     * @param kind      指标
     * @param dimension 维度（无维度时是<strong>空串</strong>）
     */
    record RollupKey(long serverId, MetricKind kind, String dimension) {
    }

    /**
     * 列出「有聚合数据」的租户标识（去重、升序）—— 保留期清理的驱动源。
     *
     * <p>⚠️ <strong>它与 {@code TenantDirectoryPort}（「启用中的租户」）是两个问题</strong>
     * （2026-10-12 实现 D9 时辨析）：聚合枚举「<strong>可能产生新数据</strong>的租户」
     * （目录），而清理枚举「<strong>已有数据</strong>的租户」——
     * 后者必须连<strong>已停用租户</strong>的历史数据一起按保留期清掉，
     * 否则它们<strong>永远占着磁盘</strong>，且<strong>不报错</strong>。
     *
     * @return 租户标识（升序）
     */
    List<Long> findTenantIds();

    /**
     * 按保留期清理<strong>某个租户</strong>某档位的旧桶（{@code §59}；
     * 各租户的保留期可不同，见 {@code 00-scope} D9）。
     *
     * <p>⚠️ 这是本表<strong>唯一</strong>的删除入口 —— 没有按 id 删、没有删单个桶：
     * 观测数据只允许被「保留期」这一条规则删除。
     *
     * @param tenantId    租户标识
     * @param granularity 档位
     * @param cutoff      早于此时刻的桶被删除（严格 {@code <}，等于的不删）
     * @return 删除的行数
     */
    int deleteOlderThan(long tenantId, Granularity granularity, Instant cutoff);
}
