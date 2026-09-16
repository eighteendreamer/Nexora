package com.nexora.iam.domain.service;

import java.time.Duration;
import java.util.Objects;

/**
 * 登录失败锁定策略。
 *
 * <p>对应 {@code 02-domain-model.md} §12 与设计决策 D14（5 次 / 锁 15 分钟）。
 * 阈值与时长是<strong>可配置项</strong>（AGENTS.md：可配置项不硬编码），
 * 因此本服务不读常量而是由装配方注入，避免在领域层出现 {@code @Value}。
 *
 * <p>本策略只做判定，不改变状态：计数与锁定由 {@code User} 聚合承载，
 * 保证状态机只有一处实现。
 */
public class LoginAttemptPolicy {

    private final int maxAttempts;
    private final Duration lockDuration;

    /**
     * 构造策略。
     *
     * @param maxAttempts  触发锁定的连续失败次数，必须大于 0
     * @param lockDuration 锁定时长，必须为正
     */
    public LoginAttemptPolicy(int maxAttempts, Duration lockDuration) {
        if (maxAttempts <= 0) {
            throw new IllegalArgumentException("登录失败锁定阈值必须大于 0，实际：" + maxAttempts);
        }
        Objects.requireNonNull(lockDuration, "锁定时长不能为空");
        if (lockDuration.isZero() || lockDuration.isNegative()) {
            throw new IllegalArgumentException("锁定时长必须为正，实际：" + lockDuration);
        }
        this.maxAttempts = maxAttempts;
        this.lockDuration = lockDuration;
    }

    /**
     * 判断给定失败次数是否已达锁定阈值。
     *
     * @param failedAttempts 连续失败次数
     * @return 达到阈值返回 {@code true}
     */
    public boolean shouldLock(int failedAttempts) {
        return failedAttempts >= maxAttempts;
    }

    /** @return 触发锁定的连续失败次数。 */
    public int maxAttempts() {
        return maxAttempts;
    }

    /** @return 锁定时长。 */
    public Duration lockDuration() {
        return lockDuration;
    }
}
