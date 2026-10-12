package com.nexora.monitor.domain.service;

import com.nexora.monitor.domain.model.AlertRule;
import com.nexora.monitor.domain.model.AlertState;
import com.nexora.monitor.domain.model.Comparator;
import com.nexora.monitor.domain.model.ConditionOutcome;
import com.nexora.monitor.domain.model.MetricValue;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * 规则求值器（{@code 02-domain-model.md} §五 / §7.2，用例 316–330）。
 * <strong>纯函数</strong>：不读库、不发通知、不改任何东西。
 *
 * <h2>⚠️ 它<u>只</u>产出「状态机允许的转换」</h2>
 * <p>{@code 02} §5.2 的 13 条转换里，本类只会产出那 <strong>9 条合法</strong>的 ——
 * 4 条非法边（{@code OK → FIRING} / {@code FIRING → OK} / {@code FIRING → PENDING} /
 * {@code RESOLVED → FIRING} / {@code RESOLVED → RESOLVED}）<strong>在结构上就产生不出来</strong>。
 * ⚠️ 这是<strong>刻意的</strong>：让非法边只在 {@link AlertState#requireTransitionTo}
 * 里出现一次，而不是靠调用方记得避开。
 *
 * <h2>⚠️⚠️ 「值未知」<u>不</u>推进状态机</h2>
 * <p>{@link ConditionOutcome#UNKNOWN} 直接原样返回当前状态与计数
 * （见 {@link ConditionOutcome} 的说明：当成「不满足」会误报恢复，
 * 当成「满足」会误报触发）。
 *
 * <h2>⚠️ 通知与状态推进是<u>两件事</u></h2>
 * <p>本类只回答「该不该发」；<strong>沉默期</strong>与<strong>是否已发过</strong>
 * 由应用层用 {@code Alert.isSilenced(now)} / {@code notifiedAt} 判 ——
 * ⚠️ <strong>沉默期内状态照常推进</strong>（否则沉默期结束时会漏掉中间的变化）。
 */
public final class AlertRuleEvaluator {

    private AlertRuleEvaluator() {
    }

    /**
     * 一次求值的<strong>结果</strong>。
     *
     * @param nextState               目标状态
     * @param nextConsecutiveBreaches 推进后的「已连续不满足次数」
     * @param notifyFired             是否该发<strong>触发</strong>通知
     * @param notifyResolved          是否该发<strong>恢复</strong>通知
     */
    public record Decision(
            AlertState nextState,
            int nextConsecutiveBreaches,
            boolean notifyFired,
            boolean notifyResolved) {
    }

    /**
     * 把「当前读数」判成三态。
     *
     * <p>⚠️ <strong>判不了就返回 {@link ConditionOutcome#UNKNOWN}</strong> ——
     * 不要「默认不满足」（那会让一次采不到被读成「恢复了」）。
     *
     * @param value     读数（可能未知）
     * @param comparator 比较符
     * @param threshold 阈值
     * @return 三态判定
     * @throws NullPointerException 参数为空
     */
    public static ConditionOutcome metricOutcome(
            MetricValue value, Comparator comparator, BigDecimal threshold) {
        Objects.requireNonNull(value, "读数不可为空 —— 未知请用 MetricValue.unknown()");
        Objects.requireNonNull(comparator, "比较符不可为空");
        Objects.requireNonNull(threshold, "阈值不可为空");
        if (value.isUnknown()) {
            return ConditionOutcome.UNKNOWN;
        }
        return comparator.test(value.requireKnown(), threshold.doubleValue())
                ? ConditionOutcome.SATISFIED
                : ConditionOutcome.NOT_SATISFIED;
    }

    /**
     * 求值一次。
     *
     * @param rule          规则（提供去抖阈值）
     * @param currentState  当前状态
     * @param currentBreaches 当前「已连续不满足次数」（⚠️ 从<strong>持久列</strong>读，不是推断）
     * @param outcome       本次条件判定
     * @return 决策
     * @throws NullPointerException 参数为空
     */
    public static Decision evaluate(
            AlertRule rule,
            AlertState currentState,
            int currentBreaches,
            ConditionOutcome outcome) {
        Objects.requireNonNull(rule, "规则不可为空");
        Objects.requireNonNull(currentState, "当前状态不可为空");
        Objects.requireNonNull(outcome, "条件判定不可为空");
        if (outcome == ConditionOutcome.UNKNOWN) {
            // ⚠️ 不推进、不通知、**也不清零计数** —— 清零会让一次采不到
            //    把已经攒够的去抖窗口**悄悄重置**。
            return new Decision(currentState, currentBreaches, false, false);
        }
        AlertState next;
        int nextBreaches;
        if (outcome == ConditionOutcome.SATISFIED) {
            switch (currentState) {
                case OK -> {
                    // ⚠️ 第一次不满足 → PENDING（**不是** FIRING）。
                    //    「必须经 PENDING」是为了让**去抖有落点** ——
                    //    即使 consecutiveBreaches = 1 也走两步。
                    next = AlertState.PENDING;
                    nextBreaches = 1;
                }
                case PENDING -> {
                    nextBreaches = currentBreaches + 1;
                    next = nextBreaches >= rule.consecutiveBreaches()
                            ? AlertState.FIRING
                            : AlertState.PENDING;
                }
                case FIRING -> {
                    // ⚠️ 持续不满足 → 自转换（**合法**）。计数继续涨，
                    //    便于界面上看到「已经坏了多久」。
                    next = AlertState.FIRING;
                    nextBreaches = currentBreaches + 1;
                }
                case RESOLVED -> {
                    // 刚恢复又坏了 → 重新走一遍去抖（计数从 1 开始）。
                    next = AlertState.PENDING;
                    nextBreaches = 1;
                }
                default -> throw new IllegalStateException("未覆盖的状态：" + currentState);
            }
        } else {
            switch (currentState) {
                case OK -> {
                    next = AlertState.OK;
                    nextBreaches = 0;
                }
                case PENDING -> {
                    // 去抖窗口内恢复了 → 撤销（**不通知** —— 它从没响过）。
                    next = AlertState.OK;
                    nextBreaches = 0;
                }
                case FIRING -> {
                    // ⚠️ **必须**经 RESOLVED —— 否则「恢复通知」发不出去，
                    //    而那是运维最需要的一条。
                    next = AlertState.RESOLVED;
                    nextBreaches = 0;
                }
                case RESOLVED -> {
                    // 下一次求值正常 → 收尾（RESOLVED 保留了一次求值的窗口，
                    // 让界面上看得见「它刚才响过」）。
                    next = AlertState.OK;
                    nextBreaches = 0;
                }
                default -> throw new IllegalStateException("未覆盖的状态：" + currentState);
            }
        }
        // ⚠️ 通知的判据来自**状态机本身**（firesOn / resolvesOn），
        //    而不是在这里再写一遍「从哪到哪要发」——那会是同一条规则的**第二份实现**。
        return new Decision(
                next, nextBreaches, currentState.firesOn(next), currentState.resolvesOn(next));
    }
}
