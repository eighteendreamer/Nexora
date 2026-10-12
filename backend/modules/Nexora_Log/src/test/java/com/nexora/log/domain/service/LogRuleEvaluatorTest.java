package com.nexora.log.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.log.domain.model.AlertSeverity;
import com.nexora.log.domain.model.ConditionKind;
import com.nexora.log.domain.model.LogAlert;
import com.nexora.log.domain.model.LogRule;
import com.nexora.log.domain.model.LogRuleState;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link LogRuleEvaluator} 单测（{@code 09} 用例 611–620 —— 两态 + 冷却）。
 *
 * <h2>⚠️ 与 M12 的四态<u>刻意不同</u></h2>
 * <p>没有 PENDING（阈值本身就是「窗口内 ≥ N 次」）；「从未触发」由<strong>没有行</strong>表达。
 */
class LogRuleEvaluatorTest {

    private static final Instant NOW = Instant.parse("2026-10-12T12:00:00Z");

    private static LogRule rule(int threshold, int silenceMinutes) {
        return new LogRule(
                1L, "r", 7L, ConditionKind.KEYWORD, "OOM", 300, threshold,
                AlertSeverity.CRITICAL, silenceMinutes, List.of("email"), "t", NOW);
    }

    @Test
    @DisplayName("611：首次达标（没有行）→ FIRE")
    void 首次达标FIRE() {
        assertThat(LogRuleEvaluator.decide(rule(3, 30), null, 3, NOW))
                .isEqualTo(LogRuleEvaluator.Action.FIRE);
        // 未达标（也没有行）→ NONE（不建行）
        assertThat(LogRuleEvaluator.decide(rule(3, 30), null, 2, NOW))
                .isEqualTo(LogRuleEvaluator.Action.NONE);
    }

    @Test
    @DisplayName("612/613：持续 FIRING —— 冷却期内 NONE；冷却期外 NOTIFY_AGAIN")
    void 持续FIRING的冷却() {
        LogAlert alert = new LogAlert(1L, 7L, 5, NOW.minusSeconds(3600));
        alert.markNotified(NOW.minusSeconds(600)); // 10 分钟前通知过
        // 冷却 30 分钟 → 还没到
        assertThat(LogRuleEvaluator.decide(rule(3, 30), alert, 5, NOW))
                .isEqualTo(LogRuleEvaluator.Action.NONE);
        // 冷却 5 分钟 → 已到（10 > 5）
        assertThat(LogRuleEvaluator.decide(rule(3, 5), alert, 5, NOW))
                .isEqualTo(LogRuleEvaluator.Action.NOTIFY_AGAIN);
    }

    @Test
    @DisplayName("616：冷却【恰好】== silenceMinutes → 重发（>= 语义，边界要真构成边界）")
    void 冷却边界() {
        LogAlert alert = new LogAlert(1L, 7L, 5, NOW.minusSeconds(3600));
        alert.markNotified(NOW.minusSeconds(600)); // 恰好 10 分钟前
        assertThat(LogRuleEvaluator.decide(rule(3, 10), alert, 5, NOW))
                .isEqualTo(LogRuleEvaluator.Action.NOTIFY_AGAIN);
        // 差一秒没到 → NONE
        alert.markNotified(NOW.minusSeconds(599));
        assertThat(LogRuleEvaluator.decide(rule(3, 10), alert, 5, NOW))
                .isEqualTo(LogRuleEvaluator.Action.NONE);
    }

    @Test
    @DisplayName("617：silence = 0 → 持续期间【不】重发（不是「无限重发」）")
    void 零冷却不重发() {
        LogAlert alert = new LogAlert(1L, 7L, 5, NOW.minusSeconds(86400));
        alert.markNotified(NOW.minusSeconds(86400));
        assertThat(LogRuleEvaluator.decide(rule(3, 0), alert, 9, NOW))
                .isEqualTo(LogRuleEvaluator.Action.NONE);
    }

    @Test
    @DisplayName("⚠️ 投递失败重试：lastNotifiedAt 为 null（从未投出）→ 即使冷却 > 0 也重试")
    void 未投出则重试() {
        LogAlert alert = new LogAlert(1L, 7L, 5, NOW.minusSeconds(3600));
        // lastNotifiedAt 保持 null（首次投递失败过）
        assertThat(LogRuleEvaluator.decide(rule(3, 30), alert, 5, NOW))
                .isEqualTo(LogRuleEvaluator.Action.NOTIFY_AGAIN);
    }

    @Test
    @DisplayName("614：窗口内不再命中 → RESOLVE")
    void 恢复() {
        LogAlert alert = new LogAlert(1L, 7L, 5, NOW.minusSeconds(3600));
        assertThat(LogRuleEvaluator.decide(rule(3, 30), alert, 2, NOW))
                .isEqualTo(LogRuleEvaluator.Action.RESOLVE);
    }

    @Test
    @DisplayName("615：RESOLVED 后再次达标 → REFIRE（新事件：重新计时 + 重新通知）")
    void 重触发() {
        LogAlert alert = new LogAlert(1L, 7L, 2, NOW.minusSeconds(7200));
        alert.resolve(2, NOW.minusSeconds(3600));
        assertThat(alert.state()).isEqualTo(LogRuleState.RESOLVED);
        assertThat(LogRuleEvaluator.decide(rule(3, 30), alert, 3, NOW))
                .isEqualTo(LogRuleEvaluator.Action.REFIRE);
        // RESOLVED 且未达标 → NONE
        assertThat(LogRuleEvaluator.decide(rule(3, 30), alert, 2, NOW))
                .isEqualTo(LogRuleEvaluator.Action.NONE);
    }

    @Test
    @DisplayName("⚠️ 714：阈值边界 = 恰好 threshold → 触发（≥ 语义）")
    void 阈值边界() {
        assertThat(LogRuleEvaluator.decide(rule(3, 30), null, 3, NOW))
                .isEqualTo(LogRuleEvaluator.Action.FIRE);
        assertThat(LogRuleEvaluator.decide(rule(3, 30), null, 2, NOW))
                .isEqualTo(LogRuleEvaluator.Action.NONE);
    }

    @Test
    @DisplayName("⚠️ 619：恢复通知的时长 = resolvedAt − firedAt；不适用给 0（文案层再变空串）")
    void 持续时长() {
        LogAlert alert = new LogAlert(1L, 7L, 5, NOW.minusSeconds(3600));
        alert.resolve(0, NOW);
        assertThat(alert.durationMinutes(alert.resolvedAt())).isEqualTo(60);
    }
}
