package com.nexora.database.api;

import java.util.Optional;

/**
 * 数据库查询门面（{@code 01-module-design.md} D112）—— <strong>v1 先留最小面</strong>。
 *
 * <p>预期消费方（<strong>未交付</strong>）：<strong>M18 Report</strong>（数据集取数 = 同一条只读执行链）。
 * ⚠️ 按 {@code 06-event-contract} 的同一条纪律「订阅方必须真实存在」——
 * <strong>本门面当前没有消费者</strong>，因此它<strong>刻意只保留一个方法</strong>
 * （扩面的前提是出现真实的调用方与它的具体需求）。
 *
 * <h2>⚠️⚠️ 它复用 D101 的<u>整条链</u>——签名上不给旁路</h2>
 * <p>校验（检查器）→ 归属/状态检查 → 会话只读 → 限额 → 审计 → 历史，<strong>一步不少</strong>。
 * 方法签名里<strong>没有</strong>「已校验」开关，也<strong>没有</strong> raw 执行方法 ——
 * 「形状上不给旁路」：想绕过检查器<strong>没有参数可传</strong>（与「前端永远传不了
 * 已校验标记」同一条红线）。
 *
 * <h2>⚠️ 三条约束（与 Web 层同源，不是「简化版」）</h2>
 * <ol>
 *   <li><strong>租户显式传入</strong>（调用方可能跑在无请求上下文的线程上 ——
 *       与 M10/M13 门面同款）；</li>
 *   <li><strong>{@code maxRows} 只是「请求上限」</strong>——最终行数帽 = min(请求值, 该租户配置)，
 *       调用方<strong>给不了「超过租户帽」</strong>（夹紧在本模块内完成）；缺省（{@code null}）
 *       即用租户帽；</li>
 *   <li><strong>审计与历史照记</strong>（复用整链的自然结果）——门面调用在审计里与
 *       Web 调用无法、也不该区分：同一条链。</li>
 * </ol>
 *
 * <h2>⚠️ 失败语义（与 Web 层同一分类，只是没有 HTTP 状态码）</h2>
 * <ul>
 *   <li><strong>连接不存在 / 已软删 / 跨租户 → {@link Optional#empty()}</strong>
 *       （「不存在」不是错误 —— 与 Web 的 404 同一语义，只是这里没有状态码可给）；</li>
 *   <li>SQL 被检查器拒 / 连接停用 / 目标库失败 / 超时 → <strong>抛 {@code NexoraException}</strong>
 *       （带与 Web 层相同的错误码 —— <strong>不吞</strong>：调用方需要知道「为什么没取到数」）；</li>
 *   <li>⚠️ 没有 degradations 的位置 —— 调用方若要区分细分原因，读 {@code NexoraException}
 *       的错误码（错误码清单见本模块 {@code 04-api-contract} §四）。</li>
 * </ul>
 */
public interface DatabaseQueryFacade {

    /**
     * 执行一条只读 SQL（复用 D101 整链；审计与历史照记）。
     *
     * @param tenantId     租户标识（**显式传入**）
     * @param connectionId 连接标识（跨租户 / 不存在 → 空）
     * @param sql          只读 SQL 原文（≤ 64 KB 字节；检查器会拦下一切非只读）
     * @param maxRows      请求的行数上限（可空 = 用该租户配置的帽；给大了会被夹到租户帽）
     * @return 结果快照；连接不存在 / 已软删 / 跨租户时为空
     */
    Optional<QueryResultSnapshot> execute(long tenantId, long connectionId, String sql, Integer maxRows);

    /**
     * 生成目标连接的紧凑表结构摘要（供 AI SQL / 报表起草等跨模块只读上下文使用）。
     *
     * <p>默认实现返回空（兼容旧桩）；真实实现按 {@code maxTables} 与 {@code maxChars} 限流，
     * 连接不存在或元数据读取失败时返回空而非阻断调用方。
     *
     * @param tenantId     租户标识
     * @param connectionId 连接标识
     * @param maxTables    最多读取的表数量
     * @param maxChars     返回文本最大字符数
     * @return 表结构摘要；不可用或无表时为空
     */
    default Optional<String> describeSchema(
            long tenantId, long connectionId, int maxTables, int maxChars) {
        return Optional.empty();
    }
}
