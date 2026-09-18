package com.nexora.audit.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.audit.adapter.output.persistence.entity.AuditArchiveBatchEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 归档批次 Mapper。
 *
 * <p>与 {@link AuditLogMapper} 不同，本 Mapper 的 {@code update} 是<strong>正常使用</strong>的：
 * 批次是状态机，状态推进就是更新。
 *
 * <p>显式 bean 名的取舍理由同 {@link AuditLogMapper}。
 */
@Mapper
public interface AuditArchiveBatchMapper extends BaseMapper<AuditArchiveBatchEntity> {
}
