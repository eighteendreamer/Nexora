package com.nexora.notification.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * {@link NotificationStatus} 状态机（{@code 09-test-plan.md} §3.1，用例 1–12）。
 *
 * <p>⚠️ <strong>它是派生但物化的状态</strong>（{@code 02-domain-model} §3.1）——
 * 只有「投递行到达终态」或「确认无投递行需要投」这两个时刻，
 * 由 {@code Notification.recomputeStatus} 整体重算。
 *
 * <p>⚠️⚠️ <strong>一处刻意的「非跳步」</strong>：{@code PENDING → DELIVERED} <strong>是合法的</strong>
 * （当所有渠道都被用户偏好关掉时，一条投递行都不会产生）。
 * 跳步的判据是「没发就说到发了」—— 而这里<strong>本来就没有要发的东西</strong>。
 */
class NotificationStatusTest {

    @ParameterizedTest
    @DisplayName("✅ 四条合法边：PENDING→DELIVERING / DELIVERED、DELIVERING→三个终态")
    @CsvSource({
        "PENDING,    DELIVERING",
        "DELIVERING, DELIVERED",
        "DELIVERING, PARTIAL",
        "DELIVERING, FAILED",
    })
    void 合法边(NotificationStatus from, NotificationStatus to) {
        from.requireTransitionTo(to);
        assertThat(from).isNotEqualTo(to);
    }

    @Test
    @DisplayName("⚠️ PENDING→DELIVERED 合法：全部渠道被偏好拦掉时「无人接收」是事实（02 §3.4）")
    void 全部被拦可直达已处理完() {
        // ⚠️ 它不是跳步：没有要发的东西，所以「处理完毕」可以直接成立
        NotificationStatus.PENDING.requireTransitionTo(NotificationStatus.DELIVERED);
    }

    @ParameterizedTest
    @DisplayName("⚠️ 但 PENDING 不得直达 PARTIAL / FAILED（一条都没投，不可能部分成功/全部失败）")
    @EnumSource(value = NotificationStatus.class, names = {"PARTIAL", "FAILED"})
    void 部分与失败不可直达(NotificationStatus target) {
        assertThatThrownBy(() -> NotificationStatus.PENDING.requireTransitionTo(target))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("不允许");
    }

    @Test
    @DisplayName("⚠️ DELIVERING→DELIVERING 被拒（自身不是合法流转）")
    void 自身流转被拒() {
        assertThatThrownBy(() -> NotificationStatus.DELIVERING.requireTransitionTo(NotificationStatus.DELIVERING))
                .isInstanceOf(NexoraException.class);
    }

    @ParameterizedTest
    @DisplayName("⚠️ 三个终态都不可再迁（DELIVERED / PARTIAL / FAILED 是单向的事实）")
    @EnumSource(value = NotificationStatus.class, names = {"DELIVERED", "PARTIAL", "FAILED"})
    void 终态不可再迁(NotificationStatus terminal) {
        for (NotificationStatus target : NotificationStatus.values()) {
            assertThatThrownBy(() -> terminal.requireTransitionTo(target))
                    .as("%s → %s 必须被拒", terminal, target)
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Test
    @DisplayName("⚠️ 目标为 null 被拒")
    void 目标为空被拒() {
        assertThatThrownBy(() -> NotificationStatus.PENDING.requireTransitionTo(null))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("isTerminal：三个终态为真，PENDING / DELIVERING 为假")
    void 终态判定() {
        assertThat(NotificationStatus.DELIVERED.isTerminal()).isTrue();
        assertThat(NotificationStatus.PARTIAL.isTerminal()).isTrue();
        assertThat(NotificationStatus.FAILED.isTerminal()).isTrue();
        assertThat(NotificationStatus.PENDING.isTerminal()).isFalse();
        assertThat(NotificationStatus.DELIVERING.isTerminal()).isFalse();
    }

    @Test
    @DisplayName("⚠️ delivered() 只对 DELIVERED 为真 —— 但「用户能不能看到」看的是 IN_APP 投递行")
    void delivered语义() {
        assertThat(NotificationStatus.DELIVERED.delivered()).isTrue();
        // ⚠️ PARTIAL 也可能意味着「站内信发出去了」，因此不能用 delivered() 判断可见性
        assertThat(NotificationStatus.PARTIAL.delivered()).isFalse();
        assertThat(NotificationStatus.FAILED.delivered()).isFalse();
    }
}
