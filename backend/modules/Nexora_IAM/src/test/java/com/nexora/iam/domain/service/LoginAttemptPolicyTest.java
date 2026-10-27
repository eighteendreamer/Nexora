package com.nexora.iam.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 登录锁定参数与纯判定测试，对应 Nexora_IAM/09-test-plan.md 第 2.5 节。
 *
 * <p>失败计数和到期状态属于 User 聚合；本类不验证 HTTP 请求间的计数持久化。
 */
class LoginAttemptPolicyTest {

    @ParameterizedTest
    @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
    void 非正阈值拒绝构造(int maxAttempts) {
        assertThatThrownBy(() -> new LoginAttemptPolicy(maxAttempts, Duration.ofMinutes(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 空锁定时长拒绝构造() {
        assertThatThrownBy(() -> new LoginAttemptPolicy(3, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void 零锁定时长拒绝构造() {
        assertThatThrownBy(() -> new LoginAttemptPolicy(3, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 负锁定时长拒绝构造() {
        assertThatThrownBy(() -> new LoginAttemptPolicy(3, Duration.ofNanos(-1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 配置值原样保留且不截断时长精度() {
        Duration duration = Duration.ofSeconds(37).plusNanos(123);
        LoginAttemptPolicy policy = new LoginAttemptPolicy(3, duration);

        assertThat(policy.maxAttempts()).isEqualTo(3);
        assertThat(policy.lockDuration()).isEqualTo(duration);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3, 5, Integer.MAX_VALUE})
    void 恰好达到和超过阈值均锁定而阈值前不锁定(int threshold) {
        LoginAttemptPolicy policy = new LoginAttemptPolicy(threshold, Duration.ofMinutes(1));

        assertThat(policy.shouldLock(0)).isFalse();
        assertThat(policy.shouldLock(threshold - 1)).isFalse();
        assertThat(policy.shouldLock(threshold)).isTrue();
        if (threshold < Integer.MAX_VALUE) {
            assertThat(policy.shouldLock(threshold + 1)).isTrue();
        }
    }

    @Test
    void 允许最小正时长而不擅自限制为整分钟() {
        LoginAttemptPolicy policy = new LoginAttemptPolicy(1, Duration.ofNanos(1));

        assertThat(policy.maxAttempts()).isEqualTo(1);
        assertThat(policy.lockDuration()).isEqualTo(Duration.ofNanos(1));
        assertThat(policy.shouldLock(1)).isTrue();
    }

    @Test
    void 判定不自行累计或清零失败次数() {
        LoginAttemptPolicy policy = new LoginAttemptPolicy(3, Duration.ofMinutes(1));

        for (int i = 0; i < 4; i++) {
            assertThat(policy.shouldLock(2)).isFalse();
        }
        assertThat(policy.shouldLock(3)).isTrue();
        assertThat(policy.shouldLock(0)).isFalse();
        assertThat(policy.shouldLock(3)).isTrue();
        assertThat(policy.maxAttempts()).isEqualTo(3);
        assertThat(policy.lockDuration()).isEqualTo(Duration.ofMinutes(1));
    }
}
