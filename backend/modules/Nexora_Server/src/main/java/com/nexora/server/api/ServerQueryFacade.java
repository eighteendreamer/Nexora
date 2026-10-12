package com.nexora.server.api;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 服务器查询门面（<strong>M10 对外唯一的读契约</strong>）。
 *
 * <p>消费方：M11 Resource、M12 Monitor、M13 Log、M15 Deployment。
 * ⚠️ <strong>M12 Monitor 交付时补了两个方法</strong>（见
 * {@link #serverIdsWithSamples} 与 {@link #metricSamples}）——
 * 因为它的聚合任务<strong>必须读样本</strong>，而当时本门面<strong>没有</strong>读样本的方法。
 * ⚠️ <strong>这正是「没有消费者的对外契约无法被验证」的实例</strong>：
 * 本包从交付起就没有调用方，因此「缺了读样本的方法」<strong>不会让任何测试变红</strong>。
 *
 * <h2>⚠️ 本门面<u>不提供</u>任何「取凭据」的方法</h2>
 * <p>见 {@link ServerSnapshot} 的说明：
 * 跨模块给「能做某件事的能力」，而不是给「做那件事的原料」。
 *
 * <h2>⚠️ 所有方法显式带 {@code tenantId}</h2>
 * <p>与仓储同源：不提供「不带租户」的重载 ——
 * 跨租户读<strong>不会报错</strong>，只会静默读到别人的数据。
 */
public interface ServerQueryFacade {

    /**
     * 按标识查（带租户过滤，不含已软删除的）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 快照，不存在时为空
     */
    Optional<ServerSnapshot> findById(long tenantId, long serverId);

    /**
     * 批量按标识查（避免 N+1）。
     *
     * @param tenantId  租户标识
     * @param serverIds 服务器标识集合
     * @return 快照列表（缺失的标识被忽略）
     */
    List<ServerSnapshot> findByIds(long tenantId, Collection<Long> serverIds);

    /**
     * 统计租户下的服务器数。
     *
     * @param tenantId 租户标识
     * @return 服务器数
     */
    long countByTenant(long tenantId);

    /**
     * 列出在 {@code [from, to]} 内<strong>有指标样本</strong>的服务器标识。
     *
     * <p>⚠️ <strong>它刻意只返回 id，不返回样本</strong> ——
     * 消费方（M12 的聚合任务）要按服务器逐个取样本（每台一次查询），
     * 而「一次取回全租户的样本」在 100 台 × 7 天的量级下是<strong>百万行</strong>。
     *
     * <p>⚠️ 它走 {@code (tenant_id, sampled_at)} 索引，**不扫样本本身**。
     *
     * @param tenantId 租户标识
     * @param from     起始时间（含）
     * @param to       结束时间（含）
     * @return 服务器标识列表（可能为空）
     */
    List<Long> serverIdsWithSamples(long tenantId, Instant from, Instant to);

    /**
     * 取某台服务器在 {@code [from, to]} 内的指标样本（<strong>按时间升序</strong>）。
     *
     * <p>⚠️ <strong>必须给 {@code limit}</strong> —— 没有它，一次误传「过去 7 天」
     * 会返回 10 080 条 × 16 列。消费方（M12）的稳态只取最近几分钟。
     *
     * <p>⚠️ 返回值里的数值字段可为 {@code null}（「采不到」）——
     * 见 {@link MetricSampleSnapshot}。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @param from     起始时间（含）
     * @param to       结束时间（含）
     * @param limit    最多返回多少条（**必须为正**）
     * @return 样本列表（按时间升序，可能为空）
     */
    List<MetricSampleSnapshot> metricSamples(
            long tenantId, long serverId, Instant from, Instant to, int limit);

    /**
     * 取某台服务器<strong>最新一份</strong>样本（总览页要的是「现在多少」）。
     *
     * <h2>⚠️ 为什么不能靠 {@link #metricSamples} 加 {@code limit=1} 代替</h2>
     * <p>它的返回是<strong>按时间升序</strong>的 —— {@code limit=1} 拿到的是窗口里
     * <strong>最早</strong>的那一条，而不是最新的。而反过来「把窗口开得足够大再取最后一条」
     * 会让一次总览调用扫过整段保留期（7 天 = 10 080 条 × 16 列）。
     *
     * <p>⚠️ 本方法<strong>不是新能力</strong>：M10 的仓储早就有
     * {@code ServerMetricSampleRepository.findLatest(tenantId, serverId)}，
     * 只是<strong>没接到 api 上</strong>（{@code MEMORY.md} 2.22：签名与注释都在 ⇒ 只是没接线）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 最新一份样本，<strong>从未采过时为空</strong>
     */
    Optional<MetricSampleSnapshot> latestSample(long tenantId, long serverId);

    /**
     * 分页列出本租户的服务器（<strong>总览页要「服务器卡片」</strong>）。
     *
     * <h2>⚠️ 为什么不能用 {@link #serverIdsWithSamples} 代替</h2>
     * <p>后者只返回<strong>时间范围内有样本</strong>的服务器 —— 而
     * <strong>「一台已经死掉的服务器」恰恰不会出现在那个列表里</strong>。
     * 总览页看不到它，等于<strong>最需要被看见的故障被藏了起来</strong>
     * （而它不报错，只表现为「列表短了一点」）。
     *
     * <p>⚠️ 本方法<strong>不是新能力</strong>：M10 的
     * {@code ServerRepository.list(ServerQuery)} 早就有分页查询
     * （{@code MEMORY.md} 2.22：签名与注释都在 ⇒ 只是没接线）。
     *
     * <p>⚠️ 不返回 {@code ServerQuery} 那种领域类型 —— 那会让调用方依赖 M10 的
     * {@code application} 包（{@code AGENTS.md} 模块边界）。
     *
     * @param tenantId   租户标识
     * @param pageNumber 页码（<strong>从 1 开始</strong>）
     * @param pageSize   每页条数（1–100）
     * @return 服务器快照（按 M10 既有的排序）
     */
    List<ServerSnapshot> findPage(long tenantId, int pageNumber, int pageSize);

    /**
     * 判断某台服务器是否在线。
     *
     * <p>⚠️ 单独提供这个方法（而不是让消费方读 {@code onlineStatus} 再比较）
     * 是为了让「什么算在线」这个判断<strong>只有一处实现</strong>。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return {@code true} 仅当服务器存在且状态是 {@code ONLINE}
     */
    boolean isOnline(long tenantId, long serverId);
}
