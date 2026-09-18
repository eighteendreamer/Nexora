package com.nexora.audit.domain.repository;

import com.nexora.audit.domain.model.AuditArchiveBatch;
import com.nexora.core.common.pagination.PageSlice;
import java.util.Optional;

/**
 * 归档批次仓储。
 *
 * <p>与 {@link AuditLogRepository} 不同，本仓储<strong>有更新</strong>：
 * 批次是状态机（流程表），状态推进就是更新。这是本模块唯一可更新的聚合，
 * 因为「归档流程走到哪一步」本身需要被记录与追踪。
 *
 * <p>它<strong>不能</strong>用来改审计记录——两者是不同的聚合、不同的表。
 */
public interface AuditArchiveBatchRepository {

    /**
     * 保存（不存在则插入，存在则更新）。
     *
     * @param batch 批次
     * @return 保存后的批次
     */
    AuditArchiveBatch save(AuditArchiveBatch batch);

    /**
     * 按标识查询。
     *
     * @param batchId 批次标识
     * @return 批次，不存在时为空
     */
    Optional<AuditArchiveBatch> findById(long batchId);

    /**
     * 分页查询全部批次（按创建时间倒序）。
     *
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数
     * @return 分页结果
     */
    PageSlice<AuditArchiveBatch> page(int pageNumber, int pageSize);

    /**
     * 该分区是否已有进行中的批次（非终态）。
     *
     * <p>库层的部分唯一索引 {@code uk_audit_archive_batch_active} 是最终防线，
     * 本方法用于给出可读的 409 而不是让数据库报唯一键冲突。
     *
     * @param partitionName 分区名
     * @return 存在进行中批次返回 {@code true}
     */
    boolean existsActiveByPartition(String partitionName);
}
