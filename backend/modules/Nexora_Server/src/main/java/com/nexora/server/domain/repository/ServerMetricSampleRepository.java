package com.nexora.server.domain.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 服务器指标样本仓储（<strong>只追加 + 滚动保留 7 天</strong>）。
 *
 * <p>⚠️ <strong>本仓储不提供 {@code update} / {@code deleteById}</strong> ——
 * 样本是<strong>观测事实</strong>，改一个历史样本等于<strong>篡改观测记录</strong>。
 * 用接口的形状强制这一点（与 M09 的版本表同形态）。
 *
 * <p>唯一的删除入口是 {@link #deleteOlderThan(Instant)}（滚动清理）。
 */
public interface ServerMetricSampleRepository {

    /**
     * 追加一条样本。
     *
     * <p>⚠️ 同一 {@code (serverId, sampledAt)} 重复插入会被库层的
     * {@code uk_metric_server_time} 拒绝 —— 那正是<strong>心跳重试</strong>的场景。
     *
     * <p>⚠️ <strong>{@code tenantId} 与 {@code serverId} 是<u>方法参数</u>而不是
     * {@code MetricSampleView} 的字段</strong> —— 读模型描述的是「一条样本」，
     * 而「它属于谁」是<strong>写入时才知道的上下文</strong>。
     * 把它们放进读模型会让每个读取路径都要填两个它不关心的字段。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @param sample   样本
     */
    void append(long tenantId, long serverId, MetricSampleView sample);

    /**
     * 查某服务器在时间窗口内的样本（按时间升序）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @param from     起始时间（含）
     * @param to       结束时间（含）
     * @param limit    最多返回多少条
     * @return 样本列表
     */
    List<MetricSampleView> findRange(long tenantId, long serverId, Instant from, Instant to, int limit);

    /**
     * 查某服务器<strong>最近一条</strong>样本（详情页用）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 样本，从未采集过时为空
     */
    Optional<MetricSampleView> findLatest(long tenantId, long serverId);

    /**
     * 列出在 {@code [from, to]} 内<strong>有样本</strong>的服务器标识（去重）。
     *
     * <p>⚠️ 它<strong>不读样本本身</strong> —— 只走 {@code (tenant_id, sampled_at)} 索引。
     * 存在的理由是「消费方要按服务器逐个取样本，但**不知道有哪些服务器**」。
     *
     * @param tenantId 租户标识
     * @param from     起始时间（含）
     * @param to       结束时间（含）
     * @return 服务器标识列表（可能为空）
     */
    List<Long> findServerIdsWithSamples(long tenantId, Instant from, Instant to);

    /**
     * 删除早于某时刻的样本（滚动清理）。
     *
     * @param before 时间界限
     * @return 删除行数
     */
    int deleteOlderThan(Instant before);

    /**
     * 指标样本读模型。
     *
     * <p>⚠️ <strong>所有数值字段都可为 {@code null}</strong> ——
     * 「采集不到」与「值为 0」是两件事（{@code 03-database-design.md} §3.6）。
     * 调用方<strong>必须把 {@code null} 渲染成「—」而不是 {@code 0}</strong>。
     *
     * @param sampledAt      采样时间
     * @param cpuUsagePct    CPU 使用率（%），可为 {@code null}
     * @param load1          1 分钟负载，可为 {@code null}
     * @param load5          5 分钟负载，可为 {@code null}
     * @param load15         15 分钟负载，可为 {@code null}
     * @param memTotalKb     内存总量（KB），可为 {@code null}
     * @param memAvailableKb 可用内存（KB），可为 {@code null}
     * @param swapTotalKb    交换区总量（KB），可为 {@code null}
     * @param swapFreeKb     可用交换区（KB），可为 {@code null}
     * @param diskJson       磁盘（每挂载点一条）的 jsonb 字符串，可为 {@code null}
     * @param netJson        网卡（每网卡一条）的 jsonb 字符串，可为 {@code null}
     * @param uptimeSeconds  运行时长（秒），可为 {@code null}
     */
    record MetricSampleView(
            Instant sampledAt,
            java.math.BigDecimal cpuUsagePct,
            java.math.BigDecimal load1,
            java.math.BigDecimal load5,
            java.math.BigDecimal load15,
            Long memTotalKb,
            Long memAvailableKb,
            Long swapTotalKb,
            Long swapFreeKb,
            String diskJson,
            String diskIoJson,
            String netJson,
            Long uptimeSeconds,
            Integer tcpEstablished,
            Integer procRunning,
            Integer procTotal) {
    }
}
