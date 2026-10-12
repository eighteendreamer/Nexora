package com.nexora.log.domain.service;

import com.nexora.log.domain.model.LogAlert;
import com.nexora.log.domain.model.LogRule;
import com.nexora.log.domain.model.LogRuleState;
import java.time.Duration;
import java.time.Instant;

/**
 * 规则评估（{@code 02-domain-model.md} §5.3）—— <strong>纯函数</strong>：
 * 给定「规则 + 当前告警行（可空）+ 本轮命中数」，决定本轮要执行的动作。
 *
 * <h2>⚠️⚠️ 两态 + 冷却（与 M12 四态<u>刻意不同</u>）</h2>
 * <pre>
 * 无行 ──命中 ≥ 阈值──► FIRING ──（窗口内命中 &lt; 阈值）──► RESOLVED ──命中 ≥ 阈值──► FIRING（重触发）
 *                        │
 *                        └─ 持续命中：每 silenceMinutes 重发一次（0 = 不重发）
 * </pre>
 *
 * <p>⚠️ <strong>没有 PENDING 去抖</strong>：阈值本身就是「窗口内 ≥ N 次」——
 * 再加一层「连续 N 轮」是同一件事说两遍（且会让「配了 3 次」变成实际「3×3 次」）。
 *
 * <p>⚠️ <strong>命中数怎么来</strong>：不是逐行匹配（平台的），而是<strong>向 Loki 提一个
 * 聚合查询</strong>（{@code count_over_time}）——评估服务负责，本类只吃结果数字。
 */
public final class LogRuleEvaluator {

    /** 本轮要执行的动作。 */
    public enum Action {

        /** 无需动作（行不存在且未命中；或持续 FIRING 且未到重发时刻 —— 只刷新命中数）。 */
        NONE,

        /** 首次（或重触发后首次）进入 {@code FIRING}：落库 + 通知一次。 */
        FIRE,

        /** 持续 {@code FIRING} 且冷却已到：只投递（状态行只刷新命中数）。 */
        NOTIFY_AGAIN,

        /** 窗口内不再命中：进入 {@code RESOLVED} + 发恢复通知（带持续时长）。 */
        RESOLVE,

        /** {@code RESOLVED} 后再次达标：**覆写 firedAt、清空 resolvedAt** + 通知一次。 */
        REFIRE
    }

    private LogRuleEvaluator() {
    }

    /**
     * 决定本轮的动作。
     *
     * @param rule     规则
     * @param current  当前告警行（{@code null} = 从未触发）
     * @param hitCount 本轮窗口内命中数（来自 Loki 聚合查询）
     * @param now      当前时刻
     * @return 动作
     */
    public static Action decide(LogRule rule, LogAlert current, int hitCount, Instant now) {
        boolean breached = hitCount >= rule.threshold();
        if (current == null) {
            return breached ? Action.FIRE : Action.NONE;
        }
        if (current.state() == LogRuleState.FIRING) {
            if (!breached) {
                return Action.RESOLVE;
            }
            return shouldRenotify(rule, current, now) ? Action.NOTIFY_AGAIN : Action.NONE;
        }
        // RESOLVED：再达标 → 重触发（不是「刷新」—— 这是一个新的事件，要重新计时与通知）
        return breached ? Action.REFIRE : Action.NONE;
    }

    /**
     * 持续 {@code FIRING} 期间本轮是否应重发。
     *
     * @param rule    规则
     * @param current 当前告警行
     * @param now     当前时刻
     * @return {@code true} = 重发
     */
    static boolean shouldRenotify(LogRule rule, LogAlert current, Instant now) {
        if (rule.silenceMinutes() == 0) {
            // ⚠️ 0 = **不重发**（不是「无限重发」）——「暂时别烦我」的极端就是完全安静。
            return false;
        }
        Instant last = current.lastNotifiedAt();
        if (last == null) {
            // 首次的投递失败过（lastNotifiedAt 仍为 null）→ 本轮重试。
            return true;
        }
        // ⚠️ 边界：恰好 == silenceMinutes → 重发（`>=` 语义，用例 616）。
        return !last.plus(Duration.ofMinutes(rule.silenceMinutes())).isAfter(now);
    }
}
