package com.nexora.monitor.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * {@link AlertState} 状态机的用例（{@code 09-test-plan.md} 用例 316–330）。
 *
 * <h2>⚠️⚠️ 本类最重要的一组：<u>自转换</u></h2>
 * <p>{@code PENDING} / {@code FIRING} 的自转换<strong>合法</strong>，
 * 而 {@code RESOLVED} 的<strong>非法</strong> —— 与 M20 的 {@code NotificationStatus}
 * （<strong>禁止</strong>一切自转换）<strong>刻意相反</strong>。
 * ⚠️ <strong>判据：逐个状态问「它能不能持续」，不要照抄别的状态机。</strong>
 */
class AlertStateTest {

    @ParameterizedTest(name = "合法：{0} → {1}")
    @CsvSource({
        "OK, PENDING",
        "PENDING, OK",
        "PENDING, PENDING",
        "PENDING, FIRING",
        "FIRING, FIRING",
        "FIRING, RESOLVED",
        "RESOLVED, OK",
        "RESOLVED, PENDING"
    })
    @DisplayName("用例 316–323：8 条合法转换")
    void legalTransitions(AlertState from, AlertState to) {
        assertThatCode(() -> from.requireTransitionTo(to)).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "非法：{0} → {1}")
    @CsvSource({
        "OK, FIRING",
        "FIRING, OK",
        "FIRING, PENDING",
        "RESOLVED, FIRING",
        "RESOLVED, RESOLVED"
    })
    @DisplayName("用例 324–328：5 条非法转换")
    void illegalTransitions(AlertState from, AlertState to) {
        assertThatThrownBy(() -> from.requireTransitionTo(to))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("324 `OK → FIRING` 非法 —— 必须经 PENDING，否则去抖没有落点")
    void mustPassThroughPending() {
        // ⚠️ 即使 consecutiveBreaches = 1 也走 OK → PENDING → FIRING 两步。
        assertThatThrownBy(() -> AlertState.OK.requireTransitionTo(AlertState.FIRING))
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> AlertState.OK.requireTransitionTo(AlertState.PENDING))
                .doesNotThrowAnyException();
        assertThatCode(() -> AlertState.PENDING.requireTransitionTo(AlertState.FIRING))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("325 `FIRING → OK` 非法 —— 必须先到 RESOLVED，否则恢复通知发不出去")
    void mustPassThroughResolved() {
        assertThatThrownBy(() -> AlertState.FIRING.requireTransitionTo(AlertState.OK))
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> AlertState.FIRING.requireTransitionTo(AlertState.RESOLVED))
                .doesNotThrowAnyException();
        assertThatCode(() -> AlertState.RESOLVED.requireTransitionTo(AlertState.OK))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("328 自转换集合**恰好**是 {PENDING, FIRING}（防「照抄 M20 的禁止自转换」）")
    void selfTransitionSetIsExactlyPendingAndFiring() {
        List<AlertState> selfAllowed = new ArrayList<>();
        for (AlertState state : AlertState.values()) {
            try {
                state.requireTransitionTo(state);
                selfAllowed.add(state);
            } catch (NexoraException expected) {
                // 不允许自转换 —— 正是 RESOLVED 该有的行为。
            }
        }

        assertThat(selfAllowed)
                .as("持续型中间态允许自转换；「已收尾的事实」不允许")
                .containsExactly(AlertState.PENDING, AlertState.FIRING);
    }

    @Test
    @DisplayName("目标为 null 时抛异常（不是静默通过）")
    void rejectsNullTarget() {
        assertThatThrownBy(() -> AlertState.OK.requireTransitionTo(null))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("firesOn / resolvesOn 只认那两条边（通知规则只有一份实现）")
    void notificationEdges() {
        assertThat(AlertState.PENDING.firesOn(AlertState.FIRING)).isTrue();
        assertThat(AlertState.FIRING.resolvesOn(AlertState.RESOLVED)).isTrue();

        // 其它任何组合都不发通知 —— 尤其「去抖窗口内恢复」（PENDING → OK）。
        assertThat(AlertState.PENDING.firesOn(AlertState.PENDING)).isFalse();
        assertThat(AlertState.OK.resolvesOn(AlertState.PENDING)).isFalse();
        assertThat(AlertState.PENDING.resolvesOn(AlertState.OK))
                .as("去抖窗口内恢复**不通知** —— 它从没响过")
                .isFalse();
        assertThat(AlertState.RESOLVED.firesOn(AlertState.OK)).isFalse();
    }
}
