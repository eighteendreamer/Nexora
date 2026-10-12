package com.nexora.monitor.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 告警持久化实体，对应 {@code observability.alert}（{@code V1200}）。
 *
 * <h2>⚠️ 本表存的是「<u>当前状态</u>」，不是历史</h2>
 * <p>唯一索引 {@code uk_alert_rule_subject (tenant_id, rule_id, subject_key)}
 * 保证<strong>一条规则对一个对象只有一条告警</strong>。
 * ⚠️ 代价如实登记：「过去 24h 响过几次」<strong>查不出来</strong>。
 *
 * <h2>⚠️⚠️ {@code consecutiveBreaches} 是<u>持久证据</u></h2>
 * <p>「曾经离开过某个状态」<strong>不能只看当前状态</strong> ——
 * 回退型状态机里它会<strong>再次成立</strong>。
 * 因此求值时<strong>读它、加它、写它</strong>，<strong>不靠「状态 + 时间戳」推断</strong>
 * （{@code firstBreachAt} 只能告诉你「第一次坏是什么时候」，
 * <strong>不能</strong>告诉你「连续坏了多少次」）。
 *
 * <h2>⚠️ 时间戳与状态必须一致（库层 {@code ck_alert_state_shape}，<u>双向</u>）</h2>
 * <p>{@code OK} 却带着 {@code firstBreachAt} 是<strong>自相矛盾</strong>的行 ——
 * 它会让「这条告警到底响过没有」<strong>没有唯一答案</strong>。
 *
 * <h2>⚠️ 「确认」与「静默」是两件事</h2>
 * <p>{@code acknowledgedAt/By} <strong>不</strong>改变通知行为，
 * {@code silencedUntil} 才改变 —— 合成一个「已处理」会让
 * 「我看到了但还没修」<strong>静默地停止后续通知</strong>。
 */
@Table(value = "alert", schema = "observability")
public class AlertEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 规则标识 */
    private Long ruleId;

    /** 告警对象（{@code "server:12"} / {@code "probe:34"}） */
    private String subjectKey;

    /** 状态（{@code AlertState.name()}） */
    private String state;

    /** ⚠️ 已连续不满足的次数（持久证据） */
    private Integer consecutiveBreaches;

    /** 首次不满足时刻 */
    private Instant firstBreachAt;

    /** 触发时刻 */
    private Instant startedAt;

    /** 恢复时刻 */
    private Instant resolvedAt;

    /** 沉默期截止 */
    private Instant silencedUntil;

    /** 上次成功通知的时刻 */
    private Instant notifiedAt;

    /** 「我看到了」的时刻 */
    private Instant acknowledgedAt;

    /** 「我看到了」的人 */
    private String acknowledgedBy;

    /** 乐观锁版本 */
    private Long version;

    /** 创建时刻 */
    private Instant createdAt;

    /** 更新时刻 */
    private Instant updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public Long getRuleId() {
        return ruleId;
    }

    public void setRuleId(Long ruleId) {
        this.ruleId = ruleId;
    }

    public String getSubjectKey() {
        return subjectKey;
    }

    public void setSubjectKey(String subjectKey) {
        this.subjectKey = subjectKey;
    }

    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    public Integer getConsecutiveBreaches() {
        return consecutiveBreaches;
    }

    public void setConsecutiveBreaches(Integer consecutiveBreaches) {
        this.consecutiveBreaches = consecutiveBreaches;
    }

    public Instant getFirstBreachAt() {
        return firstBreachAt;
    }

    public void setFirstBreachAt(Instant firstBreachAt) {
        this.firstBreachAt = firstBreachAt;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public void setResolvedAt(Instant resolvedAt) {
        this.resolvedAt = resolvedAt;
    }

    public Instant getSilencedUntil() {
        return silencedUntil;
    }

    public void setSilencedUntil(Instant silencedUntil) {
        this.silencedUntil = silencedUntil;
    }

    public Instant getNotifiedAt() {
        return notifiedAt;
    }

    public void setNotifiedAt(Instant notifiedAt) {
        this.notifiedAt = notifiedAt;
    }

    public Instant getAcknowledgedAt() {
        return acknowledgedAt;
    }

    public void setAcknowledgedAt(Instant acknowledgedAt) {
        this.acknowledgedAt = acknowledgedAt;
    }

    public String getAcknowledgedBy() {
        return acknowledgedBy;
    }

    public void setAcknowledgedBy(String acknowledgedBy) {
        this.acknowledgedBy = acknowledgedBy;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
