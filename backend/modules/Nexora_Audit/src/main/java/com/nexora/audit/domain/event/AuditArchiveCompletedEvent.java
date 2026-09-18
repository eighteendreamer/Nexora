package com.nexora.audit.domain.event;

import com.nexora.audit.domain.model.ArchiveBatchStatus;
import java.time.Instant;
import java.util.Objects;

/**
 * 审计归档完成事件。
 *
 * <p>归档批次到达 {@code DETACHED} 或 {@code PURGED} 时发布。
 *
 * <p><strong>为什么归档完成要发事件</strong>（{@code 06-event-contract.md} §4.3）：
 * 归档是<strong>唯一能删除审计的动作</strong>。「哪个时间段的数据已经不在在线表里了」
 * 这件事必须可被监控与通知——否则「查不到某个月的审计」会被当成系统故障，
 * 而实际是正常归档。
 *
 * <p>{@code rowCount} 用包装类型而不是 {@code long}：{@code DETACHED} 时必然有行数，
 * 但事件在状态机上是通用的，用 {@code null} 表达「本状态不携带」比用 {@code 0}
 * 表达更诚实——{@code 0} 会被误读成「归档了一个空分区」。
 *
 * @param batchId       归档批次标识
 * @param partitionName 被归档的分区名
 * @param rangeStart    分区覆盖范围起点（含）
 * @param rangeEnd      分区覆盖范围终点（不含）
 * @param rowCount      归档行数；本状态不携带时为 {@code null}
 * @param status        到达的状态（{@code DETACHED} 或 {@code PURGED}）
 * @param occurredAt    事件发生时间
 */
public record AuditArchiveCompletedEvent(
        Long batchId,
        String partitionName,
        Instant rangeStart,
        Instant rangeEnd,
        Long rowCount,
        ArchiveBatchStatus status,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 必要字段为空
     */
    public AuditArchiveCompletedEvent {
        Objects.requireNonNull(batchId, "批次标识不能为空");
        Objects.requireNonNull(partitionName, "分区名不能为空");
        Objects.requireNonNull(rangeStart, "范围起点不能为空");
        Objects.requireNonNull(rangeEnd, "范围终点不能为空");
        Objects.requireNonNull(status, "状态不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
