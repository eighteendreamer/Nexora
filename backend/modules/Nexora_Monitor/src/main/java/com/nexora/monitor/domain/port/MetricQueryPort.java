package com.nexora.monitor.domain.port;

import com.nexora.monitor.domain.model.MetricKind;
import com.nexora.monitor.domain.model.MetricSample;
import com.nexora.monitor.domain.model.MetricValue;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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
 * （列名收在 {@code MetricCatalog} 一处）。
 *
 * <h2>⚠️ 失败用<u>返回值</u>表达，不让异常穿出</h2>
 * <p>「M10 读不到」不是异常，是<strong>一种状态</strong> ——
 * 它对应「曲线显示数据不可用」，而<strong>不是</strong>让整个请求 500
 * （{@code 01} D110 的降级矩阵）。
 *
 * <h2>⚠️ 三个方法<u>全部</u>带 {@code tenantId}</h2>
 * <p>与 M10 的 {@code ServerQueryFacade} 一致 —— 跨租户的枚举由<strong>调用方</strong>
 * （{@code MetricRollupService} + {@link TenantDirectoryPort}）完成，
 * 而不是把「跨租户」这个属性藏进本端口（那会让<strong>任何</strong>调用方都能一次读到
 * 全部租户的服务器）。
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
     * 取某台服务器<strong>最新一份</strong>样本里的若干指标值。
     *
     * <p>⚠️ 值可能是「<strong>未知</strong>」（{@link MetricValue#unknown()}）——
     * 调用方<strong>不能</strong>把它当成 0（{@code 02} §6.1）。
     *
     * <p>⚠️ <strong>返回里带 {@code sampledAt}</strong>（而不是另开一个方法）：
     * 「值」与「这份数据有多新」是<strong>同一次查询的两个侧面</strong>，
     * 拆成两个方法会让总览页<strong>发两次完全相同的查询</strong>。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @param kinds    要取的指标
     * @return 最新样本；<strong>从未采过时为空</strong>
     */
    Optional<LatestSample> latest(long tenantId, long serverId, Collection<MetricKind> kinds);

    /**
     * 取某租户在时间范围内<strong>有样本</strong>的服务器标识。
     *
     * <p>聚合任务靠它<strong>枚举工作集</strong> —— 而不是「列出所有服务器再逐台查」
     * （那会把没有样本的服务器也扫一遍）。
     *
     * @param tenantId 租户标识
     * @param from     起始（含）
     * @param to       结束（不含）
     * @return 服务器标识
     */
    List<Long> serversWithSamples(long tenantId, Instant from, Instant to);

    /**
     * 一台服务器最新样本的快照。
     *
     * @param sampledAt 采样时刻（⚠️ 前端必须显示它，否则「曲线不动」与「数据停了」分不清）
     * @param values    指标 → 读数（<strong>可能整份都是「未知」</strong>）
     */
    record LatestSample(Instant sampledAt, Map<MetricKind, MetricValue> values) {
    }
}
