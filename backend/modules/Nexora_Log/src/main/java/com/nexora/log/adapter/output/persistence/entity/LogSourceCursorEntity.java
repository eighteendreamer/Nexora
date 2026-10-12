package com.nexora.log.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 源游标持久化实体，对应 {@code observability.log_source_cursor}（{@code V1300}）。
 *
 * <h2>⚠️ 主键是 {@code source_id}（非自增）</h2>
 * <p>一个源一行 —— {@code @Id(keyType = KeyType.None)}（keyType 必须显式给，
 * 否则 MyBatis-Flex 会当成自增列去回填）。
 *
 * <h2>⚠️ {@code cursor} 是 {@code NOT NULL DEFAULT ''}</h2>
 * <p><strong>空串 = 「从未成功采集过」</strong>（不是 NULL —— 少一档语义、少一类判断）。
 * <p>⚠️ 失败形状由 {@code ck_log_cursor_failure_shape} <strong>双向</strong>约束：
 * {@code consecutiveFailures = 0} ⇔ {@code lastFailureKind} 为 NULL ——
 * {@code SourceCursor} 的 {@code markSuccess} / {@code markFailure} 保证不出自相矛盾的组合。
 */
@Table(value = "log_source_cursor", schema = "observability")
public class LogSourceCursorEntity {

    /** 源标识（主键） */
    @Id(keyType = KeyType.None)
    private Long sourceId;

    /** 租户标识（冗余） */
    private Long tenantId;

    /** 服务器标识（冗余 —— 采集轮驱动查询用） */
    private Long serverId;

    /** 类型（冗余 —— 解析游标形态时不必回查源表） */
    private String kind;

    /** 游标原文（空串 = 从未成功采集） */
    private String cursor;

    /** 上次成功时刻（可空） */
    private Instant lastSuccessAt;

    /** 连续失败次数 */
    private Integer consecutiveFailures;

    /** 失败分类（可空） */
    private String lastFailureKind;

    /** 更新时刻 */
    private Instant updatedAt;

    /** @return 源标识 */
    public Long getSourceId() {
        return sourceId;
    }

    /** @param sourceId 源标识 */
    public void setSourceId(Long sourceId) {
        this.sourceId = sourceId;
    }

    /** @return 租户标识 */
    public Long getTenantId() {
        return tenantId;
    }

    /** @param tenantId 租户标识 */
    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    /** @return 服务器标识 */
    public Long getServerId() {
        return serverId;
    }

    /** @param serverId 服务器标识 */
    public void setServerId(Long serverId) {
        this.serverId = serverId;
    }

    /** @return 类型 */
    public String getKind() {
        return kind;
    }

    /** @param kind 类型 */
    public void setKind(String kind) {
        this.kind = kind;
    }

    /** @return 游标原文 */
    public String getCursor() {
        return cursor;
    }

    /** @param cursor 游标原文 */
    public void setCursor(String cursor) {
        this.cursor = cursor;
    }

    /** @return 上次成功时刻 */
    public Instant getLastSuccessAt() {
        return lastSuccessAt;
    }

    /** @param lastSuccessAt 上次成功时刻 */
    public void setLastSuccessAt(Instant lastSuccessAt) {
        this.lastSuccessAt = lastSuccessAt;
    }

    /** @return 连续失败次数 */
    public Integer getConsecutiveFailures() {
        return consecutiveFailures;
    }

    /** @param consecutiveFailures 连续失败次数 */
    public void setConsecutiveFailures(Integer consecutiveFailures) {
        this.consecutiveFailures = consecutiveFailures;
    }

    /** @return 失败分类 */
    public String getLastFailureKind() {
        return lastFailureKind;
    }

    /** @param lastFailureKind 失败分类 */
    public void setLastFailureKind(String lastFailureKind) {
        this.lastFailureKind = lastFailureKind;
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
