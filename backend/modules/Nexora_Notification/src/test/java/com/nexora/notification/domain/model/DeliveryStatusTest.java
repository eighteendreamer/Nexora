package com.nexora.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * {@link DeliveryStatus} 状态机（{@code 09-test-plan.md} §3.2，用例 13–30）。
 *
 * <p>⚠️ <strong>{@code 02-domain-model} §3.3 的「非法转换清单」就是本类的用例清单</strong> ——
 * 那张表逐行对应下面的一条断言。
 *
 * <p>⚠️ 它是本模块<strong>幂等的核心</strong>（{@code 01} D103）：
 * 投递是<strong>不可逆副作用</strong>，重复发送无法撤销。
 */
class DeliveryStatusTest {

    /** 全部取值（供「终态不可再迁」的遍历用）。 */
    private static final List<DeliveryStatus> ALL = List.of(DeliveryStatus.values());

    // ── 合法边（4 条）────────────────────────────────────────────

    @ParameterizedTest
    @DisplayName("✅ 四条合法边：PENDING→SENDING、SENDING→DELIVERED / PENDING / FAILED")
    @CsvSource({
        "PENDING,   SENDING",
        "SENDING,   DELIVERED",
        "SENDING,   PENDING",
        "SENDING,   FAILED",
    })
    void 合法边(DeliveryStatus from, DeliveryStatus to) {
        from.requireTransitionTo(to);
        // 走到这里没抛异常即为通过（requireTransitionTo 只做校验，不改状态）
        assertThat(from).isNotEqualTo(to);
    }

    @Test
    @DisplayName("⚠️ SENDING→PENDING 是 D103 的恢复路径（不是「回退」）")
    void 重试回收是合法边() {
        // 「已记账、正在发」的行超时后放回 PENDING 再投 —— 这是 D103 的代价（宁可漏发可补）
        DeliveryStatus.SENDING.requireTransitionTo(DeliveryStatus.PENDING);
    }

    // ── 非法边（10 条）───────────────────────────────────────────

    @ParameterizedTest
    @DisplayName("⚠️ 跳步：PENDING 不得直达 DELIVERED / FAILED（没经过 SENDING = 没发就说到发了）")
    @EnumSource(value = DeliveryStatus.class, names = {"DELIVERED", "FAILED"})
    void 跳步被拒(DeliveryStatus target) {
        assertThatThrownBy(() -> DeliveryStatus.PENDING.requireTransitionTo(target))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("不允许");
    }

    @Test
    @DisplayName("⚠️ SENDING→SENDING 被拒（并发重复领取会让同一条被发两次）")
    void 重复领取被拒() {
        assertThatThrownBy(() -> DeliveryStatus.SENDING.requireTransitionTo(DeliveryStatus.SENDING))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("SENDING");
    }

    @ParameterizedTest
    @DisplayName("⚠️ 三个终态都不可再迁（DELIVERED 是单向事实；FAILED→PENDING 会让重试上限形同虚设；"
            + "SUPPRESSED 是「没投」，更不可能变成「投了」）")
    @EnumSource(value = DeliveryStatus.class, names = {"DELIVERED", "FAILED", "SUPPRESSED"})
    void 终态不可再迁(DeliveryStatus terminal) {
        for (DeliveryStatus target : ALL) {
            assertThatThrownBy(() -> terminal.requireTransitionTo(target))
                    .as("%s → %s 必须被拒", terminal, target)
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Test
    @DisplayName("⚠️ 目标为 null 被拒（不是静默通过）")
    void 目标为空被拒() {
        assertThatThrownBy(() -> DeliveryStatus.PENDING.requireTransitionTo(null))
                .isInstanceOf(NexoraException.class);
    }

    // ── nextAfterFailure：重试上限规则的唯一实现 ────────────────

    @Test
    @DisplayName("失败后：未达上限 → PENDING（重试）；已达上限 → FAILED（终态）")
    void 失败后的去向() {
        assertThat(DeliveryStatus.SENDING.nextAfterFailure(1, 3)).isEqualTo(DeliveryStatus.PENDING);
        assertThat(DeliveryStatus.SENDING.nextAfterFailure(2, 3)).isEqualTo(DeliveryStatus.PENDING);
        assertThat(DeliveryStatus.SENDING.nextAfterFailure(3, 3)).isEqualTo(DeliveryStatus.FAILED);
    }

    @Test
    @DisplayName("⚠️ nextAfterFailure 与库层 ck_..._failed_shape 方向一致（FAILED ⟹ 试够了）")
    void 与库层约束方向一致() {
        // 库层：status = 'FAILED' ⟹ attempt_count >= max_attempts
        // 本方法：只有 attemptCount >= maxAttempts 才给 FAILED —— 两者同向
        assertThat(DeliveryStatus.SENDING.nextAfterFailure(3, 3))
                .as("第 3 次失败时 attempt == max，才允许 FAILED")
                .isEqualTo(DeliveryStatus.FAILED);
    }

    @ParameterizedTest
    @DisplayName("⚠️ nextAfterFailure 的三个前置：非 SENDING / 上限非正 / 次数越界，都被拒")
    @CsvSource({
        // 上限为 0
        "3, 0",
        // 次数为 0
        "0, 3",
        // 次数超过上限
        "4, 3",
    })
    void 失败去向的前置校验(int attemptCount, int maxAttempts) {
        assertThatThrownBy(() -> DeliveryStatus.SENDING.nextAfterFailure(attemptCount, maxAttempts))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("⚠️ 只有 SENDING 才谈得上「失败之后」")
    void 非发送中不可判失败去向() {
        assertThatThrownBy(() -> DeliveryStatus.PENDING.nextAfterFailure(1, 3))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("SENDING");
    }

    // ── isTerminal ──────────────────────────────────────────────

    @Test
    @DisplayName("isTerminal：DELIVERED / FAILED / SUPPRESSED 是终态")
    void 终态判定() {
        assertThat(DeliveryStatus.DELIVERED.isTerminal()).isTrue();
        assertThat(DeliveryStatus.FAILED.isTerminal()).isTrue();
        assertThat(DeliveryStatus.SUPPRESSED.isTerminal())
                .as("SUPPRESSED 是终态：这一行永远不会有第二次投递机会")
                .isTrue();
        assertThat(DeliveryStatus.PENDING.isTerminal()).isFalse();
        assertThat(DeliveryStatus.SENDING.isTerminal()).isFalse();
    }

    // ── SUPPRESSED（O-50）────────────────────────────────────────

    @ParameterizedTest
    @DisplayName("⚠️ 任何状态都不得<u>迁入</u> SUPPRESSED（它只能由「新建」产生）")
    @EnumSource(DeliveryStatus.class)
    void 不得迁入suppressed(DeliveryStatus from) {
        // 判据：SUPPRESSED 的含义是「**根本没打算投**」——那是创建时的决定，
        // 不是投递过程中的一次状态变化。若允许 PENDING → SUPPRESSED，
        // 就等于允许「排队之后被悄悄取消」，而这会与「重试」混在一起：
        // 用户看到的是「没发」，但数据里看不出是偏好拦的还是一次取消。
        assertThatThrownBy(() -> from.requireTransitionTo(DeliveryStatus.SUPPRESSED))
                .as("%s → SUPPRESSED 必须被拒", from)
                .isInstanceOf(NexoraException.class);
    }
}
