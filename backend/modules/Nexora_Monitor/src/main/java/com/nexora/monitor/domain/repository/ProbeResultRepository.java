package com.nexora.monitor.domain.repository;

import com.nexora.monitor.domain.model.ProbeResult;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 探测记录仓储（{@code 02-domain-model.md} §一 第 4 条：<strong>只追加</strong>）。
 *
 * <h2>⚠️ 没有 {@code update} / {@code delete}</h2>
 * <p>它是<strong>事实表</strong> —— 一次历史探测的结果不会被修改。
 * 缺这两个方法不是遗漏，而是<strong>让「改历史」在编译期就不可能</strong>。
 */
public interface ProbeResultRepository {

    /**
     * 追加一条记录。
     *
     * @param result 探测结果
     * @return 带标识的结果
     */
    ProbeResult insert(ProbeResult result);

    /**
     * 分页查某个探测项的记录（<strong>倒序</strong>，最近的在前）。
     *
     * @param tenantId 租户标识
     * @param probeId  探测项标识
     * @param offset   偏移
     * @param limit    条数
     * @return 记录
     */
    List<ProbeResult> findPage(long tenantId, long probeId, int offset, int limit);

    /**
     * 某个探测项的记录总数。
     *
     * @param tenantId 租户标识
     * @param probeId  探测项标识
     * @return 总数
     */
    long countByProbe(long tenantId, long probeId);

    /**
     * 批量取「上次探测时刻」（<strong>避免 N+1</strong>）。
     *
     * <p>⚠️ 调度要判「这个探测项到期了没有」，而判据是
     * <strong>「上次探测时刻 + interval ≤ now」</strong>。
     * 逐条查会让一轮调度变成 N 次查询（M10 的端口批量查是同一手法）。
     *
     * @param tenantId 租户标识
     * @param probeIds 探测项标识集合
     * @return 探测项标识 → 上次探测时刻（<strong>从未探过的项不在结果里</strong>）
     */
    Map<Long, Instant> lastProbedAt(long tenantId, Collection<Long> probeIds);
}
