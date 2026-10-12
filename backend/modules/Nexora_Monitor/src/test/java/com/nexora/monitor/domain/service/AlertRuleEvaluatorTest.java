package com.nexora.monitor.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.monitor.domain.model.AlertRule;
import com.nexora.monitor.domain.model.AlertSeverity;
import com.nexora.monitor.domain.model.AlertState;
import com.nexora.monitor.domain.model.Comparator;
import com.nexora.monitor.domain.model.ConditionOutcome;
import com.nexora.monitor.domain.model.MetricKind;
import com.nexora.monitor.domain.model.MetricValue;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link AlertRuleEvaluator} 的用例（{@code 09-test-plan.md} 用例 330 与 §3.1 的三态判定）。
 *
 * <h2>⚠️ 本类的两条重点</h2>
 * <ol>
 *   <li><strong>去抖</strong>：{@code OK → PENDING → FIRING} <strong>必须两步</strong>；</li>
 *   <li><strong>「值未知」不推进状态机</strong> —— 它<strong>既不</strong>等于「满足」
 *       也<strong>不</strong>等于「不满足」（{@code ConditionOutcome} 的说明）。</li>
 * </ol>
 */
class AlertRuleEvaluatorTest {

    private static final Instant NOW = Instant.parse("2026-10-11T04:05:00Z");

    /** 一条「CPU 使用率 > 90」的规则，去抖 3 次。 */
    private static AlertRule cpuRule(int consecutiveBreaches) {
        return new AlertRule(
                1L,
                "CPU 过高",
                MetricKind.CPU_USAGE,
                Comparator.GT,
                new BigDecimal("90"),
                consecutiveBreaches,
                AlertSeverity.CRITICAL,
                0,
                List.of("EMAIL"),
                "tester",
                NOW);
    }

    @Test
    @DisplayName("去抖：OK → PENDING（1 次）→ PENDING（2 次）→ FIRING（3 次）")
    void debouncesThroughPending() {
        AlertRule rule = cpuRule(3);

        AlertRuleEvaluator.Decision first =
                AlertRuleEvaluator.evaluate(rule, AlertState.OK, 0, ConditionOutcome.SATISFIED);
        assertThat(first.nextState()).isEqualTo(AlertState.PENDING);
        assertThat(first.nextConsecutiveBreaches()).isEqualTo(1);
        assertThat(first.notifyFired()).as("去抖窗口内**不**通知").isFalse();

        AlertRuleEvaluator.Decision second =
                AlertRuleEvaluator.evaluate(rule, AlertState.PENDING, 1, ConditionOutcome.SATISFIED);
        assertThat(second.nextState()).isEqualTo(AlertState.PENDING);
        assertThat(second.nextConsecutiveBreaches()).isEqualTo(2);
        assertThat(second.notifyFired()).isFalse();

        AlertRuleEvaluator.Decision third =
                AlertRuleEvaluator.evaluate(rule, AlertState.PENDING, 2, ConditionOutcome.SATISFIED);
        assertThat(third.nextState()).isEqualTo(AlertState.FIRING);
        assertThat(third.nextConsecutiveBreaches()).isEqualTo(3);
        assertThat(third.notifyFired()).as("达到阈值才通知").isTrue();
    }

    @Test
    @DisplayName("去抖 = 1 时也走两步（OK → PENDING → FIRING），不直达 FIRING")
    void singleBreachStillGoesThroughPending() {
        AlertRule rule = cpuRule(1);

        AlertRuleEvaluator.Decision first =
                AlertRuleEvaluator.evaluate(rule, AlertState.OK, 0, ConditionOutcome.SATISFIED);
        assertThat(first.nextState())
                .as("必须经 PENDING —— 否则去抖没有落点")
                .isEqualTo(AlertState.PENDING);

        AlertRuleEvaluator.Decision second =
                AlertRuleEvaluator.evaluate(rule, AlertState.PENDING, 1, ConditionOutcome.SATISFIED);
        assertThat(second.nextState()).isEqualTo(AlertState.FIRING);
    }

    @Test
    @DisplayName("去抖窗口内恢复：PENDING → OK，且**不通知**（它从没响过）")
    void recoversInsideDebounceWindow() {
        AlertRuleEvaluator.Decision decision =
                AlertRuleEvaluator.evaluate(
                        cpuRule(3), AlertState.PENDING, 2, ConditionOutcome.NOT_SATISFIED);

        assertThat(decision.nextState()).isEqualTo(AlertState.OK);
        assertThat(decision.nextConsecutiveBreaches()).isZero();
        assertThat(decision.notifyFired()).isFalse();
        assertThat(decision.notifyResolved()).isFalse();
    }

    @Test
    @DisplayName("恢复：FIRING → RESOLVED 并发恢复通知；下一次正常才收尾成 OK")
    void recoversThroughResolved() {
        AlertRule rule = cpuRule(3);

        AlertRuleEvaluator.Decision firedToResolved =
                AlertRuleEvaluator.evaluate(rule, AlertState.FIRING, 5, ConditionOutcome.NOT_SATISFIED);
        assertThat(firedToResolved.nextState()).isEqualTo(AlertState.RESOLVED);
        assertThat(firedToResolved.notifyResolved())
                .as("恢复通知是运维最需要的一条")
                .isTrue();

        AlertRuleEvaluator.Decision settled =
                AlertRuleEvaluator.evaluate(rule, AlertState.RESOLVED, 0, ConditionOutcome.NOT_SATISFIED);
        assertThat(settled.nextState())
                .as("RESOLVED 保留一次求值的窗口，让界面上看得见「它刚才响过」")
                .isEqualTo(AlertState.OK);
    }

    @Test
    @DisplayName("持续不满足：FIRING → FIRING（自转换合法），计数继续涨")
    void keepsFiring() {
        AlertRuleEvaluator.Decision decision =
                AlertRuleEvaluator.evaluate(cpuRule(3), AlertState.FIRING, 5, ConditionOutcome.SATISFIED);

        assertThat(decision.nextState()).isEqualTo(AlertState.FIRING);
        assertThat(decision.nextConsecutiveBreaches()).isEqualTo(6);
        assertThat(decision.notifyFired()).as("沉默期内不重复通知").isFalse();
    }

    @Test
    @DisplayName("刚恢复又坏了：RESOLVED → PENDING，去抖重新开始（计数回到 1）")
    void resolvedThenBreachingAgain() {
        AlertRuleEvaluator.Decision decision =
                AlertRuleEvaluator.evaluate(cpuRule(3), AlertState.RESOLVED, 0, ConditionOutcome.SATISFIED);

        assertThat(decision.nextState()).isEqualTo(AlertState.PENDING);
        assertThat(decision.nextConsecutiveBreaches()).isEqualTo(1);
    }

    @Test
    @DisplayName("⚠️⚠️ 「值未知」**不推进**状态机、不通知、**也不清零计数**")
    void unknownDoesNotAdvance() {
        AlertRule rule = cpuRule(3);

        // 当成「不满足」会误报恢复；当成「满足」会误报触发 —— 正确处置是原地不动。
        AlertRuleEvaluator.Decision fromPending =
                AlertRuleEvaluator.evaluate(rule, AlertState.PENDING, 2, ConditionOutcome.UNKNOWN);
        assertThat(fromPending.nextState()).isEqualTo(AlertState.PENDING);
        assertThat(fromPending.nextConsecutiveBreaches())
                .as("清零会让一次采不到把攒够的去抖窗口悄悄重置")
                .isEqualTo(2);
        assertThat(fromPending.notifyFired()).isFalse();
        assertThat(fromPending.notifyResolved()).isFalse();

        AlertRuleEvaluator.Decision fromFiring =
                AlertRuleEvaluator.evaluate(rule, AlertState.FIRING, 7, ConditionOutcome.UNKNOWN);
        assertThat(fromFiring.nextState())
                .as("采不到不能读成「已恢复」")
                .isEqualTo(AlertState.FIRING);
        assertThat(fromFiring.notifyResolved()).isFalse();
    }

    @Test
    @DisplayName("metricOutcome：未知读数 → UNKNOWN（不是 NOT_SATISFIED）")
    void unknownMetricValueYieldsUnknownOutcome() {
        assertThat(AlertRuleEvaluator.metricOutcome(
                        MetricValue.unknown(), Comparator.GT, new BigDecimal("90")))
                .isEqualTo(ConditionOutcome.UNKNOWN);

        assertThat(AlertRuleEvaluator.metricOutcome(
                        MetricValue.of(new BigDecimal("95")), Comparator.GT, new BigDecimal("90")))
                .isEqualTo(ConditionOutcome.SATISFIED);

        assertThat(AlertRuleEvaluator.metricOutcome(
                        MetricValue.of(new BigDecimal("10")), Comparator.GT, new BigDecimal("90")))
                .isEqualTo(ConditionOutcome.NOT_SATISFIED);
    }

    @Test
    @DisplayName("正常路径：OK 且不满足 → 原地 OK，计数为 0")
    void staysOkWhenHealthy() {
        AlertRuleEvaluator.Decision decision =
                AlertRuleEvaluator.evaluate(cpuRule(3), AlertState.OK, 0, ConditionOutcome.NOT_SATISFIED);

        assertThat(decision.nextState()).isEqualTo(AlertState.OK);
        assertThat(decision.nextConsecutiveBreaches()).isZero();
        assertThat(decision.notifyFired()).isFalse();
        assertThat(decision.notifyResolved()).isFalse();
    }
}
