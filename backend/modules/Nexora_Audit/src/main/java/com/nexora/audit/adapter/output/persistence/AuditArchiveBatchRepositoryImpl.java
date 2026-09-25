package com.nexora.audit.adapter.output.persistence;

import static com.nexora.audit.adapter.output.persistence.entity.table.AuditArchiveBatchEntityTableDef.AUDIT_ARCHIVE_BATCH_ENTITY;

import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.audit.adapter.output.persistence.entity.AuditArchiveBatchEntity;
import com.nexora.audit.adapter.output.persistence.mapper.AuditArchiveBatchMapper;
import com.nexora.audit.domain.model.ArchiveBatchStatus;
import com.nexora.audit.domain.model.ArchiveChecksum;
import com.nexora.audit.domain.model.ArchivePartitionName;
import com.nexora.audit.domain.model.AuditArchiveBatch;
import com.nexora.audit.domain.repository.AuditArchiveBatchRepository;
import com.nexora.core.common.pagination.PageSlice;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 归档批次仓储实现（MyBatis-Flex）。
 *
 * <p>与 {@link AuditLogRepositoryImpl} 的关键差别：<strong>本实现有更新</strong>。
 * 批次是状态机，状态推进就是更新——但这条更新能力<strong>只对
 * {@code audit.audit_archive_batch} 有效</strong>，碰不到 {@code audit.audit_log}
 * 的任何一行。两者是不同聚合、不同表，不要因为「都在审计模块里」而合并。
 */
@Repository
public class AuditArchiveBatchRepositoryImpl implements AuditArchiveBatchRepository {

    private final AuditArchiveBatchMapper archiveBatchMapper;

    /**
     * 构造仓储实现。
     *
     * @param archiveBatchMapper 归档批次 Mapper
     */
    public AuditArchiveBatchRepositoryImpl(AuditArchiveBatchMapper archiveBatchMapper) {
        this.archiveBatchMapper = archiveBatchMapper;
    }

    @Override
    public AuditArchiveBatch save(AuditArchiveBatch batch) {
        AuditArchiveBatchEntity entity = toEntity(batch);
        if (batch.id() == null) {
            archiveBatchMapper.insert(entity);
        } else {
            // ignoreNulls = false：状态推进时要把 failureReason 之类的字段一并写清，
            // 用 true 会让「清空某个字段」变成静默无效操作
            archiveBatchMapper.update(entity, false);
        }
        return toDomain(entity);
    }

    @Override
    public Optional<AuditArchiveBatch> findById(long batchId) {
        return Optional.ofNullable(archiveBatchMapper.selectOneById(batchId))
                .map(AuditArchiveBatchRepositoryImpl::toDomain);
    }

    @Override
    public PageSlice<AuditArchiveBatch> page(int pageNumber, int pageSize) {
        QueryWrapper wrapper = QueryWrapper.create()
                .orderBy(AUDIT_ARCHIVE_BATCH_ENTITY.CREATED_AT.desc(),
                        AUDIT_ARCHIVE_BATCH_ENTITY.ID.desc());
        Page<AuditArchiveBatchEntity> page =
                archiveBatchMapper.paginate(pageNumber, pageSize, wrapper);
        List<AuditArchiveBatch> batches =
                page.getRecords().stream().map(AuditArchiveBatchRepositoryImpl::toDomain).toList();
        return new PageSlice<>(batches, page.getTotalRow(), pageNumber, pageSize);
    }

    @Override
    public boolean existsActiveByPartition(String partitionName) {
        // 与库层的部分唯一索引 uk_audit_archive_batch_active 是同一语义。
        // 这里先查一次是为了给出可读的 409「该分区已有进行中的归档批次」，
        // 而不是把唯一键冲突当成 500 抛出去——但**它不能替代库层约束**：
        // 两个并发请求可能同时查到「不存在」，库层索引才是最终防线
        QueryWrapper wrapper = QueryWrapper.create()
                .where(AUDIT_ARCHIVE_BATCH_ENTITY.PARTITION_NAME.eq(partitionName))
                .and(AUDIT_ARCHIVE_BATCH_ENTITY.STATUS.notIn(
                        ArchiveBatchStatus.PURGED.name(), ArchiveBatchStatus.FAILED.name()));
        return archiveBatchMapper.selectCountByQuery(wrapper) > 0L;
    }

    private static AuditArchiveBatchEntity toEntity(AuditArchiveBatch batch) {
        AuditArchiveBatchEntity entity = new AuditArchiveBatchEntity();
        entity.setId(batch.id());
        entity.setPartitionName(batch.partitionName().value());
        entity.setRangeStart(batch.rangeStart());
        entity.setRangeEnd(batch.rangeEnd());
        entity.setRowCount(batch.rowCount());
        entity.setChecksum(batch.checksum() == null ? null : batch.checksum().value());
        entity.setTargetUri(batch.targetUri());
        entity.setStatus(batch.status().name());
        entity.setFailureReason(batch.failureReason());
        entity.setCreatedAt(batch.createdAt());
        entity.setCreatedBy(batch.createdBy());
        entity.setUpdatedAt(batch.updatedAt());
        entity.setUpdatedBy(batch.updatedBy());
        return entity;
    }

    private static AuditArchiveBatch toDomain(AuditArchiveBatchEntity entity) {
        return new AuditArchiveBatch(
                entity.getId(),
                ArchivePartitionName.of(entity.getPartitionName()),
                entity.getRangeStart(),
                entity.getRangeEnd(),
                entity.getRowCount(),
                entity.getChecksum() == null ? null : new ArchiveChecksum(entity.getChecksum()),
                entity.getTargetUri(),
                ArchiveBatchStatus.valueOf(entity.getStatus()),
                entity.getFailureReason(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
