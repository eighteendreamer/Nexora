package com.nexora.log.domain.model;

import java.time.Instant;

/**
 * 源游标与失败状态（{@code 02-domain-model.md} §四）—— <strong>支撑模型，独立写路径</strong>。
 *
 * <h2>⚠️⚠️ 为什么它<u>不是</u> {@code LogSource} 的字段</h2>
 * <p>游标每轮采集都写；若挂在源行上，会<strong>每轮推高乐观锁</strong> →
 * 用户正在编辑该源时<strong>频繁 409</strong>，而<strong>他什么都没做错</strong>。
 * 且「谁改的」会混淆（配置由用户写、游标由定时任务写）。
 *
 * <h2>⚠️ 游标只在「推送 Loki 成功之后」推进（{@code 02} §4.4）</h2>
 * <p>失败 → 游标<strong>不动</strong> → 下轮重读 → <strong>可能重复</strong>（at-least-once）。
 * <strong>宁可重复，不丢</strong>——重复的行在检索时是「多了一行」，丢失是「没有过这件事」。
 *
 * <h2>⚠️ 失败形状由库层<u>双向</u>约束</h2>
 * <p>{@code ck_log_cursor_failure_shape}：{@code consecutiveFailures == 0} ⇔
 * {@code lastFailureKind == null}。本类的两个方法保证不会拼出自相矛盾的组合。
 */
public class SourceCursor {

    private final long sourceId;
    private final long tenantId;
    private final long serverId;
    private final SourceKind kind;
    private String cursor;
    private Instant lastSuccessAt;
    private int consecutiveFailures;
    private String lastFailureKind;
    private Instant updatedAt;

    /**
     * 初始游标（从未成功采集过：{@code cursor} 为空串）。
     *
     * @param source 源
     * @param now    当前时刻
     */
    public SourceCursor(LogSource source, Instant now) {
        this(source.id(), source.tenantId(), source.serverId(), source.kind(),
                "", null, 0, null, now);
    }

    /**
     * 从持久化恢复。
     *
     * @param sourceId           源标识
     * @param tenantId           租户标识
     * @param serverId           服务器标识（冗余）
     * @param kind               类型（冗余：解析游标形态时不必回查源表）
     * @param cursor             游标原文（空串 = 从未成功采集）
     * @param lastSuccessAt      上次成功时刻（可空）
     * @param consecutiveFailures 连续失败次数
     * @param lastFailureKind    失败分类（可空）
     * @param updatedAt          更新时刻
     */
    @SuppressWarnings("ParameterNumber")
    public SourceCursor(
            long sourceId, long tenantId, long serverId, SourceKind kind,
            String cursor, Instant lastSuccessAt, int consecutiveFailures,
            String lastFailureKind, Instant updatedAt) {
        this.sourceId = sourceId;
        this.tenantId = tenantId;
        this.serverId = serverId;
        this.kind = kind;
        this.cursor = cursor == null ? "" : cursor;
        this.lastSuccessAt = lastSuccessAt;
        this.consecutiveFailures = consecutiveFailures;
        this.lastFailureKind = lastFailureKind;
        this.updatedAt = updatedAt;
    }

    /**
     * 记一次成功（<strong>推 Loki 成功之后</strong>才可调用 —— {@code 02} §4.4）。
     *
     * <p>清空失败状态（{@code consecutiveFailures = 0} + {@code lastFailureKind = null}，
     * 满足库层双向约束）。
     *
     * @param newCursor 新游标（由 {@code CursorAdvance} 算出）
     * @param now       当前时刻
     */
    public void markSuccess(String newCursor, Instant now) {
        this.cursor = newCursor == null ? "" : newCursor;
        this.lastSuccessAt = now;
        this.consecutiveFailures = 0;
        this.lastFailureKind = null;
        this.updatedAt = now;
    }

    /**
     * 记一次失败（<strong>游标不动</strong> —— 下轮重读同一区间）。
     *
     * @param failureKind 失败分类（{@code UNREACHABLE} / {@code NO_CREDENTIAL} /
     *                    {@code BLOCKED} / {@code TIMEOUT} / {@code LOKI_DOWN} / …）
     * @param now         当前时刻
     */
    public void markFailure(String failureKind, Instant now) {
        this.consecutiveFailures += 1;
        this.lastFailureKind = failureKind;
        this.updatedAt = now;
    }

    // ── 只读访问 ──────────────────────────────────────────────

    /** @return 源标识 */
    public long sourceId() {
        return sourceId;
    }

    /** @return 租户标识 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 服务器标识（冗余） */
    public long serverId() {
        return serverId;
    }

    /** @return 类型（冗余） */
    public SourceKind kind() {
        return kind;
    }

    /** @return 游标原文（空串 = 从未成功采集） */
    public String cursor() {
        return cursor;
    }

    /** @return 上次成功时刻（可空 = 从未成功） */
    public Instant lastSuccessAt() {
        return lastSuccessAt;
    }

    /** @return 连续失败次数 */
    public int consecutiveFailures() {
        return consecutiveFailures;
    }

    /** @return 失败分类（可空） */
    public String lastFailureKind() {
        return lastFailureKind;
    }

    /** @return 更新时刻 */
    public Instant updatedAt() {
        return updatedAt;
    }
}
