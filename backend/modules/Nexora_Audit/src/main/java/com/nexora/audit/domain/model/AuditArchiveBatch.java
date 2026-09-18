package com.nexora.audit.domain.model;

import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.Objects;

/**
 * 审计归档批次（聚合根，有状态流程）。
 *
 * <p>与 {@link AuditLog} 的性质完全不同：后者是<strong>不可变记录</strong>（只追加），
 * 本聚合是<strong>状态机</strong>（可推进）。因此本表是本模块<strong>唯一</strong>
 * 带 {@code updated_*} 的表——这个差异是有意的，不是遗漏。
 *
 * <p><strong>状态机不允许跳步</strong>（{@code PENDING} 直接到 {@code DETACHED} 被拒绝）：
 * 跳步意味着「没校验就删了」。库层约束只能表达「某个状态必须有什么字段」，
 * 表达不了「状态只能一步步推进」，因此两层互补：
 * 应用层拦<strong>流程错误</strong>，库层拦<strong>字段缺失</strong>。
 *
 * <p><strong>归档动作本身必须留痕</strong>：一个能删审计的动作如果不被审计，
 * 整个不可变性就白做了（由应用层在每次状态推进后写审计记录保证）。
 *
 * @param id            批次标识
 * @param partitionName 被归档的分区名
 * @param rangeStart    分区覆盖范围起点（含）
 * @param rangeEnd      分区覆盖范围终点（不含）
 * @param rowCount      导出时的行数
 * @param checksum      导出文件 SHA-256
 * @param targetUri     归档目标（第一阶段 {@code file:///...}）
 * @param status        状态
 * @param failureReason 失败原因（{@code FAILED} 时必填）
 * @param createdAt     创建时间
 * @param createdBy     创建人
 * @param updatedAt     状态推进时间
 * @param updatedBy     状态推进人
 */
public record AuditArchiveBatch(
        Long id,
        ArchivePartitionName partitionName,
        Instant rangeStart,
        Instant rangeEnd,
        Long rowCount,
        ArchiveChecksum checksum,
        String targetUri,
        ArchiveBatchStatus status,
        String failureReason,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        String updatedBy) {

    /**
     * 构造批次并校验不变式。
     *
     * @throws NexoraException 不满足不变式
     */
    public AuditArchiveBatch {
        Objects.requireNonNull(partitionName, "分区名不能为空");
        Objects.requireNonNull(rangeStart, "范围起点不能为空");
        Objects.requireNonNull(rangeEnd, "范围终点不能为空");
        Objects.requireNonNull(status, "状态不能为空");
        if (!rangeStart.isBefore(rangeEnd)) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_PARTITION_INVALID,
                    "分区范围起点必须早于终点：" + rangeStart + " / " + rangeEnd);
        }
        if (status == ArchiveBatchStatus.FAILED && (failureReason == null || failureReason.isBlank())) {
            // 与库层 ck_audit_archive_batch_failure_reason 同一语义：
            // 失败批次不自动重试，必须留下原因供排查
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID, "FAILED 批次必须保留失败原因");
        }
        if (needsChecksum(status) && (checksum == null || rowCount == null)) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID,
                    "VERIFIED 及之后必须有校验和与行数，当前状态：" + status);
        }
        if (status == ArchiveBatchStatus.DETACHED
                || status == ArchiveBatchStatus.PURGED) {
            if (targetUri == null || targetUri.isBlank()) {
                throw new NexoraException(
                        AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID,
                        status + " 状态必须有导出目标（否则数据既不在库里也不在任何地方）");
            }
        }
    }

    /**
     * 创建批次（{@code PENDING}）。
     *
     * @param partitionName 分区名
     * @param targetUri     归档目标
     * @param createdBy     创建人
     * @return 新批次
     */
    public static AuditArchiveBatch pending(
            ArchivePartitionName partitionName, String targetUri, String createdBy) {
        Instant now = Instant.now();
        return new AuditArchiveBatch(
                null,
                partitionName,
                partitionName.rangeStart(),
                partitionName.rangeEnd(),
                null,
                null,
                targetUri,
                ArchiveBatchStatus.PENDING,
                null,
                now,
                createdBy,
                now,
                createdBy);
    }

    /**
     * 推进到 {@code EXPORTED}（导出完成，携带行数与校验和）。
     *
     * @param exportedRows 导出行数
     * @param exportedChecksum 导出文件校验和
     * @param exportedUri  导出目标
     * @param operator     操作人
     * @return 推进后的批次
     * @throws NexoraException 当前状态不是 {@code PENDING}
     */
    public AuditArchiveBatch exported(
            long exportedRows, ArchiveChecksum exportedChecksum, String exportedUri, String operator) {
        requireStatus(ArchiveBatchStatus.PENDING, "导出");
        return new AuditArchiveBatch(
                id,
                partitionName,
                rangeStart,
                rangeEnd,
                exportedRows,
                exportedChecksum,
                exportedUri,
                ArchiveBatchStatus.EXPORTED,
                null,
                createdAt,
                createdBy,
                Instant.now(),
                operator);
    }

    /**
     * 推进到 {@code VERIFIED}（校验和与行数比对通过）。
     *
     * @param operator 操作人
     * @return 推进后的批次
     * @throws NexoraException 当前状态不是 {@code EXPORTED}
     */
    public AuditArchiveBatch verified(String operator) {
        requireStatus(ArchiveBatchStatus.EXPORTED, "校验");
        return withStatus(ArchiveBatchStatus.VERIFIED, null, operator);
    }

    /**
     * 推进到 {@code DETACHED}（分区已从主表分离）。
     *
     * @param operator 操作人
     * @return 推进后的批次
     * @throws NexoraException 当前状态不是 {@code VERIFIED}
     */
    public AuditArchiveBatch detached(String operator) {
        requireStatus(ArchiveBatchStatus.VERIFIED, "detach");
        return withStatus(ArchiveBatchStatus.DETACHED, null, operator);
    }

    /**
     * 推进到 {@code PURGED}（分区表已 drop，终态）。
     *
     * @param operator 操作人
     * @return 推进后的批次
     * @throws NexoraException 当前状态不是 {@code DETACHED}
     */
    public AuditArchiveBatch purged(String operator) {
        requireStatus(ArchiveBatchStatus.DETACHED, "purge");
        return withStatus(ArchiveBatchStatus.PURGED, null, operator);
    }

    /**
     * 推进到 {@code FAILED}（终态，保留原因）。
     *
     * @param reason   失败原因
     * @param operator 操作人
     * @return 推进后的批次
     * @throws NexoraException 已是终态
     */
    public AuditArchiveBatch failed(String reason, String operator) {
        if (status.terminal()) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID,
                    "批次已处于终态 " + status + "，不可再推进");
        }
        return withStatus(ArchiveBatchStatus.FAILED, reason, operator);
    }

    /**
     * 是否处于非终态（进行中）。
     *
     * @return 进行中返回 {@code true}
     */
    public boolean active() {
        return !status.terminal();
    }

    private void requireStatus(ArchiveBatchStatus expected, String action) {
        if (status != expected) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_ARCHIVE_STATE_INVALID,
                    "批次状态为 " + status + "，不允许执行「" + action + "」（要求 " + expected + "）");
        }
    }

    /**
     * 该状态是否必须已具备校验和与行数。
     *
     * <p>显式枚举而不是比较 {@code ordinal()}：状态枚举的声明顺序是展示顺序，
     * 不该被当成「阶段先后」的隐式编码——将来在中间插入一个状态就会静默改语义。
     *
     * @param status 状态
     * @return 必须有校验和返回 {@code true}
     */
    private static boolean needsChecksum(ArchiveBatchStatus status) {
        return status == ArchiveBatchStatus.VERIFIED
                || status == ArchiveBatchStatus.DETACHED
                || status == ArchiveBatchStatus.PURGED;
    }

    private AuditArchiveBatch withStatus(
            ArchiveBatchStatus next, String reason, String operator) {
        return new AuditArchiveBatch(
                id,
                partitionName,
                rangeStart,
                rangeEnd,
                rowCount,
                checksum,
                targetUri,
                next,
                reason,
                createdAt,
                createdBy,
                Instant.now(),
                operator);
    }
}
