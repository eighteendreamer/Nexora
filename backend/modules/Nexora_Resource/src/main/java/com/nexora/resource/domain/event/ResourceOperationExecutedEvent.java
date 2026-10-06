package com.nexora.resource.domain.event;

import java.time.Instant;

/**
 * 一次容器操作执行完成（{@code 06-event-contract.md} §3.3）。
 *
 * <h2>⚠️⚠️ 成功与失败<u>都发</u>（不只在失败时发）</h2>
 * <p>「谁在什么时候重启了生产容器」是<strong>必须留痕</strong>的事实 ——
 * 而「重启成功了」与「重启失败了」<strong>同样是事实</strong>。
 * <p>只在失败时发会让「成功的操作」在事件流里<strong>不存在</strong>，
 * 于是订阅方（M20 通知）只能报告坏消息，无法报告「已处理」。
 *
 * <h2>⚠️⚠️ {@code containerRowId} 与 {@code containerName} 都给</h2>
 * <p>前者是<strong>稳定标识</strong>（订阅方据此关联自己的数据），
 * 后者是<strong>可读的</strong>（日志与通知里要显示「web-1 被停止了」）。
 * <p>只给 id 会让通知里出现一个看不懂的数字。
 *
 * <h2>⚠️ 服务器级操作（{@code CLEAN}）时两者都为 {@code null}</h2>
 * <p>⚠️ <strong>与契约的字面描述有出入，已回写</strong>：
 * 契约 §3.3 把 {@code containerRowId} 写成 {@code long}，
 * 但同一张表的 {@code action} 里**含 {@code CLEAN}** ——
 * 而 {@code CLEAN} 是<strong>服务器级</strong>的（「这台机器上所有未使用的资源」），
 * <strong>不针对某一个容器</strong>。
 * <p>⚠️ 因此这里用<strong>可空的 {@code Long}</strong>：
 * 强行给一个 {@code 0} 会让订阅方以为「容器 0 被清理了」。
 *
 * @param tenantId       租户标识
 * @param serverId       服务器标识
 * @param containerRowId 容器行标识（**不是** Docker 的 64 位 id；服务器级操作为 {@code null}）
 * @param containerName  容器名（**给人看**；服务器级操作为 {@code null}）
 * @param action         {@code START} / {@code STOP} / {@code RESTART} /
 *                       {@code REMOVE} / {@code REBUILD} / {@code CLEAN}
 * @param exitCode       退出码
 * @param durationMs     耗时
 * @param executedBy     操作人
 * @param occurredAt     发生时间
 */
public record ResourceOperationExecutedEvent(
        long tenantId,
        long serverId,
        Long containerRowId,
        String containerName,
        String action,
        int exitCode,
        int durationMs,
        String executedBy,
        Instant occurredAt) {
}
