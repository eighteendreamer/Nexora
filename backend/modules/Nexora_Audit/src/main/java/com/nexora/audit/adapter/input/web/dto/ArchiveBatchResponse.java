package com.nexora.audit.adapter.input.web.dto;

import com.nexora.audit.domain.model.ArchiveChecksum;
import com.nexora.audit.domain.model.AuditArchiveBatch;
import java.time.Instant;

/**
 * 归档批次响应。
 *
 * <p>对应 {@code 04-api-contract.md} §8。
 *
 * @param id            批次标识
 * @param partitionName 分区名
 * @param rangeStart    分区起始时间
 * @param rangeEnd      分区结束时间
 * @param rowCount      导出行数，未导出时为 {@code null}
 * @param checksum      归档文件校验和，未导出时为 {@code null}
 * @param targetUri     归档目标
 * @param status        批次状态
 * @param failureReason 失败原因，成功时为 {@code null}
 * @param createdAt     创建时间
 * @param createdBy     创建人
 * @param updatedAt     更新时间
 * @param updatedBy     更新人
 */
public record ArchiveBatchResponse(
        Long id,
        String partitionName,
        Instant rangeStart,
        Instant rangeEnd,
        Long rowCount,
        String checksum,
        String targetUri,
        String status,
        String failureReason,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        String updatedBy) {

    /**
     * 由领域对象转换。
     *
     * @param batch 归档批次
     * @return 响应
     */
    public static ArchiveBatchResponse from(AuditArchiveBatch batch) {
        ArchiveChecksum checksum = batch.checksum();
        return new ArchiveBatchResponse(
                batch.id(),
                batch.partitionName().value(),
                batch.rangeStart(),
                batch.rangeEnd(),
                batch.rowCount(),
                checksum == null ? null : checksum.value(),
                batch.targetUri(),
                batch.status().name(),
                batch.failureReason(),
                batch.createdAt(),
                batch.createdBy(),
                batch.updatedAt(),
                batch.updatedBy());
    }
}
