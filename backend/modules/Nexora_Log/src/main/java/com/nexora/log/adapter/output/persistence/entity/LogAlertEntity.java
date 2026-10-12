package com.nexora.log.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 告警（当前状态）持久化实体，对应 {@code observability.log_alert}（{@code V1300}）。
 *
 * <h2>⚠️ 一规则一条（{@code uk_log_alert_rule}）</h2>
 * <p>「从未触发」由<strong>没有行</strong>表达；{@code FIRING ⇄ RESOLVED} 两态由
 * {@code ck_log_alert_state_shape} <strong>双向</strong>约束：
 * {@code FIRING} ⇔ 有 {@code firedAt} 无 {@code resolvedAt}；{@code RESOLVED} ⇔ 两者都有。
 *
 * <h2>⚠️ {@code resolved_at} / {@code last_notified_at} 可空</h2>
 * <p>更新用 {@code ignoreNulls = false}：重触发时「清空 {@code resolved_at}」
 * 必须真的写 NULL（否则 CHECK 立刻拒）。
 */
@Table(value = "log_alert", schema = "observability")
public class LogAlertEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 规则标识 */
    private Long ruleId;

    /** 状态（{@code LogRuleState.name()}） */
    private String state;

    /** 本次进入 FIRING 的时刻 */
    private Instant firedAt;

    /** 恢复时刻（FIRING 时为 NULL） */
    private Instant resolvedAt;

    /** 上次成功通知的时刻（可空） */
    private Instant lastNotifiedAt;

    /** 最近一次评估的命中数 */
    private Integer hitCount;

    /** 乐观锁版本 */
    private Long version;

    /** 创建时刻 */
    private Instant createdAt;

    /** 更新时刻 */
    private Instant updatedAt;

    /** @return 标识 */
    public Long getId() {
        return id;
    }

    /** @param id 标识 */
    public void setId(Long id) {
        this.id = id;
    }

    /** @return 租户标识 */
    public Long getTenantId() {
        return tenantId;
    }

    /** @param tenantId 租户标识 */
    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    /** @return 规则标识 */
    public Long getRuleId() {
        return ruleId;
    }

    /** @param ruleId 规则标识 */
    public void setRuleId(Long ruleId) {
        this.ruleId = ruleId;
    }

    /** @return 状态 */
    public String getState() {
        return state;
    }

    /** @param state 状态 */
    public void setState(String state) {
        this.state = state;
    }

    /** @return 进入 FIRING 的时刻 */
    public Instant getFiredAt() {
        return firedAt;
    }

    /** @param firedAt 进入 FIRING 的时刻 */
    public void setFiredAt(Instant firedAt) {
        this.firedAt = firedAt;
    }

    /** @return 恢复时刻 */
    public Instant getResolvedAt() {
        return resolvedAt;
    }

    /** @param resolvedAt 恢复时刻 */
    public void setResolvedAt(Instant resolvedAt) {
        this.resolvedAt = resolvedAt;
    }

    /** @return 上次成功通知的时刻 */
    public Instant getLastNotifiedAt() {
        return lastNotifiedAt;
    }

    /** @param lastNotifiedAt 上次成功通知的时刻 */
    public void setLastNotifiedAt(Instant lastNotifiedAt) {
        this.lastNotifiedAt = lastNotifiedAt;
    }

    /** @return 最近一次评估的命中数 */
    public Integer getHitCount() {
        return hitCount;
    }

    /** @param hitCount 最近一次评估的命中数 */
    public void setHitCount(Integer hitCount) {
        this.hitCount = hitCount;
    }

    /** @return 乐观锁版本 */
    public Long getVersion() {
        return version;
    }

    /** @param version 乐观锁版本 */
    public void setVersion(Long version) {
        this.version = version;
    }

    /** @return 创建时刻 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 创建时刻 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    /** @return 更新时刻 */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** @param updatedAt 更新时刻 */
    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
