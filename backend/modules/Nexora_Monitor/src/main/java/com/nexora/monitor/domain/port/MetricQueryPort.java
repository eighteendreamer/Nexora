package com.nexora.monitor.domain.port;

import com.nexora.monitor.domain.model.MetricKind;
import com.nexora.monitor.domain.model.MetricSample;
import com.nexora.monitor.domain.model.MetricValue;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * ⭐ 指标读取端口（{@code 01-module-design.md} D101 —— <strong>本模块最重要的一个端口</strong>）。
 *
 * <h2>⚠️ 它把「指标从哪来」这个<u>会变的事实</u>关在接口后面</h2>
 * <p>{@code 00-scope} D2 定了「第一阶段不引入 Prometheus」，但<strong>将来可能引入</strong>
 * （{@code §22} 的「技术」列了它）。若领域层直接依赖样本表的形状，
 * 将来换数据源就是一次<strong>跨层重写</strong>。
 *
 * <h2>⚠️ 端口要回答「调用方的问题」，不是「数据源的表结构」</h2>
 * <p>因此<strong>没有</strong> {@code selectSamplesBetween(...)} 这种把列名泄漏出去的签名
 * （{@code MEMORY.md} 4.17：端口要把「世界的复杂性」收敛成<strong>一种</strong>形状）。
 *
 * <p>⚠️ {@link MetricSample} 是<strong>领域侧</strong>的类型（时刻 + 读数），
 * 不是 M10 的 {@code MetricSampleSnapshot} ——
 * <strong>把 jsonb 解析成「某一条维度的读数」是适配器的职责</strong>，
 * 领域层<strong>不该</strong>看见 {@code disk_json} 这种列名
 * （列名收在 {@code MetricCatalog} 一处，见它的 javadoc）。
 *
 * <h2>⚠️ 失败用<u>返回值</u>表达，不让异常穿出</h2>
 * <p>「M10 读不到」不是异常，是<strong>一种状态</strong> ——
 * 它对应「曲线显示数据不可用」，而<strong>不是</strong>让整个请求 500
 * （{@code 01} D110 的降级矩阵；{@code MEMORY.md} 4.17）。
 */
public interface MetricQueryPort {

    /**
     * 取某个（服务器 × 指标）在时间范围内的原始样本，<strong>按维度分组</strong>。
     *
     * <p>⚠️ <strong>一次返回全部维度</strong>，而不是「传一个 dimension 取一组」——
     * 聚合任务<strong>本来就要遍历所有维度</strong>（挂载点 / 网卡 / 设备），
     * 逐维度调用会把「一个窗口一次查询」变成 N 次查询
     * （而 M12 的稳态成本正是靠「一次扫完」压到 10.6 ms 的）。
     *
     * <p>⚠️ 返回的样本<strong>按时间升序</strong> —— 差分的三个边界都依赖顺序（{@code 01} D104）。
     *
     * <p>⚠️ <strong>不需要维度的指标</strong>（CPU / 负载 / 连接数…）用
     * <strong>空串</strong> {@code ""} 作键 —— 与库层 {@code dimension NOT NULL DEFAULT ''}
     * 一致（可空列进唯一索引会让去重失效）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @param kind     指标
     * @param from     起始（含）
     * @param to       结束（不含）
     * @return 维度 → 样本（<strong>读不到时返回空 Map，不抛异常</strong>）
     */
    Map<String, List<MetricSample>> rawSamplesByDimension(
            long tenantId, long serverId, MetricKind kind, Instant from, Instant to);

    /**
     * 取某台服务器<strong>最近一份</strong>样本里的若干指标值。
     *
     * <p>⚠️ 值可能是「<strong>未知</strong>」（{@link MetricValue#unknown()}）——
     * 调用方<strong>不能</strong>把它当成 0（{@code 02} §6.1）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @param kinds    要取的指标
     * @return 指标 → 读数；<strong>整份样本都不存在时返回空 Map</strong>
     */
    Map<MetricKind, MetricValue> latest(long tenantId, long serverId, Collection<MetricKind> kinds);

    /**
     * 取最近一份样本的采样时刻（总览页要显示「这份数据有多新」）。
     *
     * <p>⚠️ 没有它，「曲线不动」与「数据停了」<strong>分不清</strong>
     * （{@code 04} §3.2 的 {@code sampledAt}）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 采样时刻；没有样本时为空
     */
    java.util.Optional<Instant> latestSampledAt(long tenantId, long serverId);

    /**
     * ⚠️ <strong>跨租户</strong>取「时间范围内有样本」的服务器（按 {@code serverId} 游标分页）。
     *
     * <p>聚合任务靠它<strong>枚举工作集</strong> —— 而不是「列出所有服务器再逐台查」
     * （那会把没有样本的服务器也扫一遍）。
     *
     * <p>⚠️ 方法名里带 {@code Batch} <strong>是刻意的</strong>：与 M10 的
     * {@code findHeartbeatBatch} 同一手法 —— 让「这是唯一一条没有租户上下文的路径」
     * 在<strong>名字上</strong>就看得见，防止被误用成普通查询。
     *
     * <p>⚠️ 游标用 {@code serverId} 而不是「租户 + 服务器」复合键：
     * {@code serverId} 是 {@code bigserial}，<strong>全局唯一</strong>，
     * 因此单列游标就够（复合游标的分页条件容易写错，而写错的表现是「漏掉一批」）。
     *
     * @param afterServerId 上一批的最大服务器标识（首次传 {@code 0}）
     * @param from          起始（含）
     * @param to            结束（不含）
     * @param limit         本批条数
     * @return 服务器引用（按 {@code serverId} 升序）
     */
    List<ServerRef> serversWithSamplesBatch(long afterServerId, Instant from, Instant to, int limit);

    /**
     * 一台服务器的坐标（跨租户批量查询的返回类型）。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     */
    record ServerRef(long tenantId, long serverId) {
    }
}
