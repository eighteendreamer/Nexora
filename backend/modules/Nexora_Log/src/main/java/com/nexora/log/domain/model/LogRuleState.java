package com.nexora.log.domain.model;

/**
 * 规则告警状态（{@code 02-domain-model.md} §5.3）—— **两态 + 冷却**。
 *
 * <pre>
 * RESOLVED ──命中 ≥ 阈值──► FIRING ──（窗口内命中 &lt; 阈值）──► RESOLVED
 * </pre>
 *
 * <h2>⚠️⚠️ 与 M12 的四态（{@code OK/PENDING/FIRING/RESOLVED}）<u>刻意不同</u></h2>
 * <ul>
 *   <li><strong>没有 {@code PENDING} 去抖</strong>：M12 的去抖是「连续 N 轮不满足」；
 *       日志规则的阈值**本身就是**「窗口内 ≥ N 次」—— 再加一层连续轮次是
 *       <strong>同一件事说两遍</strong>（且会让「配了 3 次」变成实际「3×3 次」）；</li>
 *   <li><strong>没有 {@code OK}</strong>：「恢复」= 窗口内不再命中，它**必然**随窗口滑出而成立，
 *       不需要「连续」；「从未触发」由 <strong>{@code log_alert} 没有行</strong>表达
 *       （对外 JSON 里 {@code alert: null}）—— 不占一个状态值。</li>
 * </ul>
 *
 * <p>⚠️ <strong>没有行级 ack/静默</strong>（v1）：冷却在**规则级**（{@code silenceMinutes}）——
 * 「暂时别烦我」的语义由它承担，不引入第四个状态。
 */
public enum LogRuleState {

    /** 正在响（进入时通知一次；持续期间每 {@code silenceMinutes} 重发一次，0 = 不重发）。 */
    FIRING,

    /** 已恢复（进入时发一次恢复通知，带持续时长）。 */
    RESOLVED
}
