package com.nexora.log.api;

import java.time.Instant;
import java.util.List;

/**
 * 日志查询门面（{@code 01}-module-design.md §一/§3.2）—— <strong>v1 先留最小面</strong>。
 *
 * <p>预期消费方（都<strong>未交付</strong>）：<strong>M18 Report</strong>（日志统计报表）、
 * <strong>M22 AI</strong>（日志作为分析输入）。⚠️ 按 {@code 06-event-contract} 的同一条纪律
 * 「订阅方必须真实存在」——<strong>本门面当前没有消费者</strong>，
 * 因此它<strong>刻意只保留一个方法</strong>（不是「先发着」的那类；
 * 扩面的前提是出现真实的调用方与它的具体需求）。
 *
 * <h2>⚠️ 三条与 Web 层同源的约束（不是「简化版」）</h2>
 * <ol>
 *   <li><strong>租户显式传入</strong>（调用方可能跑在无请求上下文的线程上 ——
 *       与 M10 门面同款）；</li>
 *   <li><strong>时间窗必填</strong>（区间无界 = 拉全量）；跨度上限与保留期夹紧
 *       由本模块按<strong>该租户的配置</strong>执行（调用方给不了「不限」）；</li>
 *   <li>⚠️ <strong>没有「任意表达式」入口</strong> —— 参数只有服务器 / 时间 / 关键字。</li>
 * </ol>
 *
 * <p>⚠️ 失败语义：存储不可达 → 返回<strong>空列表</strong>（与 Web 层的
 * 「200 + degradations」同源的降级 —— 本门面没有 degradations 的位置，
 * 调用方若要区分「没有日志」与「存储挂了」，应等扩面（登记）。
 */
public interface LogQueryFacade {

    /**
     * 按服务器 + 时间窗 + 关键字查日志（最多 {@code limit} 行，按时间<strong>从新到旧</strong>）。
     *
     * @param tenantId 租户标识（**显式传入**）
     * @param serverId 服务器标识
     * @param from     起点（含）
     * @param to       终点（含）
     * @param keyword  行过滤关键字（可空 = 不过滤；**包含**语义、大小写不敏感）
     * @param limit    条数上限（本模块夹紧到 [1, 1000]）
     * @return 行（按时间从新到旧；存储不可达时为空列表）
     */
    List<LogLineSnapshot> search(
            long tenantId, long serverId, Instant from, Instant to, String keyword, int limit);
}
