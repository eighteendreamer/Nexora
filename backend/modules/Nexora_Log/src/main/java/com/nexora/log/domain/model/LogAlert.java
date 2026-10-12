package com.nexora.log.domain.model;

import java.time.Duration;
import java.time.Instant;

/**
 * 一条规则的告警<strong>当前状态</strong>（{@code 02-domain-model.md} §五.3）—— <strong>每规则一条</strong>。
 *
 * <h2>⚠️ 它是「当前状态」而不是「历史」</h2>
 * <p>重新触发时<strong>覆写 {@code firedAt} 并清空 {@code resolvedAt}</strong>
 * （与库层形状约束 {@code ck_log_alert_state_shape} 一致）。
 * 「谁在什么时候响过」只有<strong>通知记录</strong>可查；告警历史表是第二阶段
 * （{@code 02} §九 第 8 条）。
 *
 * <h2>⚠️ 状态推进与投递<u>解耦</u>（M12 的教训逐字）</h2>
 * <p>先推进状态（落库），后投递：<strong>投递失败不回滚状态</strong>——
 * 「通知发不出去」不该让「告警没发生过」。{@code lastNotifiedAt} 是防重复的
 * <strong>持久证据</strong>；投递失败时它保持旧值（或 {@code null}），
 * 下一轮据此<strong>重试</strong>。
 *
 * <p>⚠️ 与 M12 的 {@code Alert} 的差异：没有 {@code silencedUntil} / {@code acknowledgedBy}——
 * v1 无行级动作，冷却在规则级（{@code LogRule.silenceMinutes}）。
 */
public class LogAlert {

    private Long id;
    private final long tenantId;
    private final long ruleId;
    private LogRuleState state;
    private Instant firedAt;
    private Instant resolvedAt;
    private Instant lastNotifiedAt;
    private int hitCount;
    private long version;
    private final Instant createdAt;
    private Instant updatedAt;

    /**
     * 新建一条「正在响」的告警（{@code FIRING}）。
     *
     * @param tenantId 租户标识
     * @param ruleId   规则标识
     * @param hitCount 本次评估窗口内的命中数
     * @param now      当前时刻
     */
    public LogAlert(long tenantId, long ruleId, int hitCount, Instant now) {
        this.tenantId = tenantId;
        this.ruleId = ruleId;
        this.state = LogRuleState.FIRING;
        this.firedAt = now;
        this.resolvedAt = null;
        this.lastNotifiedAt = null;
        this.hitCount = requireHits(hitCount);
        this.version = 0L;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /**
     * 从持久化恢复。
     *
     * @return 状态模型（参数较多，逐项见字段表）
     */
    @SuppressWarnings("ParameterNumber")
    public static LogAlert restore(
            Long id, long tenantId, long ruleId, LogRuleState state, Instant firedAt,
            Instant resolvedAt, Instant lastNotifiedAt, int hitCount, long version,
            Instant createdAt, Instant updatedAt) {
        LogAlert alert = new LogAlert(tenantId, ruleId, hitCount, createdAt);
        alert.id = id;
        alert.state = state;
        alert.firedAt = firedAt;
        alert.resolvedAt = resolvedAt;
        alert.lastNotifiedAt = lastNotifiedAt;
        alert.version = version;
        alert.updatedAt = updatedAt;
        return alert;
    }

    /**
     * 进入 / 重新进入 {@code FIRING}（**覆写** {@code firedAt}、**清空** {@code resolvedAt}）。
     *
     * @param hitCount 本次命中数
     * @param now      当前时刻
     */
    public void enterFiring(int hitCount, Instant now) {
        this.state = LogRuleState.FIRING;
        this.firedAt = now;
        this.resolvedAt = null;
        this.hitCount = requireHits(hitCount);
        this.updatedAt = now;
    }

    /**
     * 进入 {@code RESOLVED}。
     *
     * @param hitCount 本次命中数
     * @param now      当前时刻
     */
    public void resolve(int hitCount, Instant now) {
        this.state = LogRuleState.RESOLVED;
        this.resolvedAt = now;
        this.hitCount = requireHits(hitCount);
        this.updatedAt = now;
    }

    /**
     * 只刷新命中数（持续 FIRING 的常规轮 / RESOLVED 后的安静轮）。
     *
     * @param hitCount 本次命中数
     * @param now      当前时刻
     */
    public void refreshHitCount(int hitCount, Instant now) {
        this.hitCount = requireHits(hitCount);
        this.updatedAt = now;
    }

    /**
     * 记一次<strong>成功投递</strong>（{@code lastNotifiedAt} 是防重复的持久证据）。
     *
     * @param now 当前时刻
     */
    public void markNotified(Instant now) {
        this.lastNotifiedAt = now;
        this.updatedAt = now;
    }

    /**
     * 本次告警的持续时长（分钟）—— 恢复通知里最有用的字段。
     *
     * @param at 参照时刻（通常 = {@code resolvedAt}）
     * @return 分钟数（{@code firedAt} 为空时返回 0）
     */
    public long durationMinutes(Instant at) {
        if (firedAt == null || at == null) {
            return 0L;
        }
        return Math.max(0L, Duration.between(firedAt, at).toMinutes());
    }

    private static int requireHits(int hitCount) {
        return Math.max(0, hitCount);
    }

    // ── 只读访问 ──────────────────────────────────────────────

    /** @return 标识 */
    public Long id() {
        return id;
    }

    /** @return 租户标识 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 规则标识 */
    public long ruleId() {
        return ruleId;
    }

    /** @return 状态 */
    public LogRuleState state() {
        return state;
    }

    /** @return 本次进入 FIRING 的时刻 */
    public Instant firedAt() {
        return firedAt;
    }

    /** @return 恢复时刻 */
    public Instant resolvedAt() {
        return resolvedAt;
    }

    /** @return 上次成功通知的时刻（可空） */
    public Instant lastNotifiedAt() {
        return lastNotifiedAt;
    }

    /** @return 最近一次评估的命中数 */
    public int hitCount() {
        return hitCount;
    }

    /** @return 乐观锁版本 */
    public long version() {
        return version;
    }

    /** @return 创建时刻 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 更新时刻 */
    public Instant updatedAt() {
        return updatedAt;
    }
}
