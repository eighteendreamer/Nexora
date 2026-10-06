package com.nexora.resource.domain.event;

import java.time.Instant;
import java.util.Map;

/**
 * 一次发现完成（{@code 06-event-contract.md} §3.1）。
 *
 * <h2>⚠️⚠️ 载荷里是「数量」而不是「清单」</h2>
 * <p>事件的暴露面 = <strong>所有订阅方 + 审计表</strong>。
 * 想要细节的订阅方<strong>调 {@code ResourceQueryFacade} 去读</strong> ——
 * 那是有权限控制的读路径，而事件是<strong>广播</strong>。
 *
 * <h2>⚠️⚠️ 一次发现只发<u>一个</u>事件（不是每条差异一个）</h2>
 * <p>一次发现可能产出几十条差异。若「为每条差异发一个事件」：
 * <ul>
 *   <li>订阅方（如 M20 通知）会把「一次发现」理解成<strong>几十次独立变化</strong> → 发几十条通知；</li>
 *   <li>事件里<strong>放不下</strong>「这批是同一轮发现的」这个上下文；</li>
 *   <li>幂等键会失效（「同一轮发现的同一个资源」是<strong>批级</strong>的概念）。</li>
 * </ul>
 *
 * <h2>⚠️ 幂等键是 {@code runId} 而不是 {@code serverId}</h2>
 * <p>同一台服务器会有<strong>很多次</strong>发现 —— 用 {@code serverId} 会把它们去重成一次。
 *
 * <h2>⚠️⚠️ M11 <u>不</u>发「容器状态变化」事件</h2>
 * <p>「容器意外退出」最像告警源，而<strong>刻意不发</strong>：
 * M11 的发现是<strong>低频</strong>的（人工 / 定时几十分钟），
 * 「容器退出了」这个事实<strong>最多延迟到下一次发现才知道</strong>。
 * <p>基于延迟几十分钟的信号做告警<strong>是危险的</strong> ——
 * 用户会以为「实时监控」，而实际可能晚半小时。
 * <p>真正的实时监控需要<strong>高频采集</strong>，那是 <strong>M12（Monitor）</strong> 的领域。
 *
 * <p><strong>判据：一个「低频采样」的模块，不能提供「实时变化」的信号 ——
 * 哪怕它确实观测到了变化。</strong>
 *
 * @param tenantId            租户标识
 * @param serverId            服务器标识
 * @param runId               轮次标识（**幂等键**）
 * @param status              {@code SUCCEEDED} / {@code PARTIAL} / {@code FAILED}
 * @param changeCounts        各类变化的**数量**（键是 {@code ResourceType} 的取值）
 * @param commandFailureCount 有几条命令失败
 * @param triggeredBy         触发者
 * @param occurredAt          发生时间
 */
public record ResourceDiscoveryCompletedEvent(
        long tenantId,
        long serverId,
        long runId,
        String status,
        Map<String, Integer> changeCounts,
        int commandFailureCount,
        String triggeredBy,
        Instant occurredAt) {

    /**
     * 构造并归一化（映射不可变）。
     *
     * @param changeCounts 各类变化数量
     */
    public ResourceDiscoveryCompletedEvent {
        changeCounts = changeCounts == null ? Map.of() : Map.copyOf(changeCounts);
    }
}
