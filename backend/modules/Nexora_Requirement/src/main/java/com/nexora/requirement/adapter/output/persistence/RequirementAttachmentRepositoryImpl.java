package com.nexora.requirement.adapter.output.persistence;

import static com.nexora.requirement.adapter.output.persistence.entity.table.RequirementAttachmentEntityTableDef.REQUIREMENT_ATTACHMENT_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.requirement.adapter.output.persistence.entity.RequirementAttachmentEntity;
import com.nexora.requirement.adapter.output.persistence.mapper.RequirementAttachmentMapper;
import com.nexora.requirement.domain.model.AttachmentFileName;
import com.nexora.requirement.domain.model.AttachmentStatus;
import com.nexora.requirement.domain.model.RequirementAttachment;
import com.nexora.requirement.domain.model.StorageKey;
import com.nexora.requirement.domain.repository.RequirementAttachmentRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 需求附件仓储实现（MyBatis-Flex）。
 *
 * <p>所有方法都带 {@code tenant_id}（与 M04 / M05 / M06 的约定一致）。
 *
 * <p><strong>物理删除</strong>（{@link #delete}）：附件是「文件」的元数据，删掉元数据后
 * 文件本身仍在对象存储里（M19 的事），而「某个附件曾经存在过」由审计承载。
 * 这与评论的软删除刻意不同——评论是业务内容，删除会让讨论上下文断裂。
 *
 * <p><strong>{@link #updateStatus} 会顺带刷新 {@code updated_at}</strong>：库层的
 * {@code DEFAULT now()} 只在 INSERT 时生效，不写它会让 {@code updated_at} 停留在
 * 创建时间——一个「看起来对但其实错」的值。接口没有携带时间戳参数，
 * 因此这里用应用时钟；{@code updated_by} 同理没有来源，保持原值。
 */
@Repository
public class RequirementAttachmentRepositoryImpl implements RequirementAttachmentRepository {

    private final RequirementAttachmentMapper requirementAttachmentMapper;

    /**
     * 构造仓储实现。
     *
     * @param requirementAttachmentMapper 附件 Mapper
     */
    public RequirementAttachmentRepositoryImpl(
            RequirementAttachmentMapper requirementAttachmentMapper) {
        this.requirementAttachmentMapper = requirementAttachmentMapper;
    }

    @Override
    public RequirementAttachment insert(RequirementAttachment attachment) {
        RequirementAttachmentEntity entity = toEntity(attachment);
        requirementAttachmentMapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public int updateStatus(long tenantId, long id, AttachmentStatus status) {
        RequirementAttachmentEntity patch = new RequirementAttachmentEntity();
        patch.setUploadStatus(status.name());
        patch.setUpdatedAt(Instant.now());
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_ATTACHMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_ATTACHMENT_ENTITY.ID.eq(id));
        return requirementAttachmentMapper.updateByQuery(patch, true, wrapper);
    }

    @Override
    public int updateStatusByStorageKey(long tenantId, String storageKey, AttachmentStatus status) {
        // ⚠️ 与 updateStatus 同一个形状，只是把「按 id」换成「按 storage_key」——
        //    事件载荷里只有 key（06-event-contract.md §3.1）。
        //    ⚠️ 天然幂等：重复执行时第二次影响 0 行（§6.3）。
        RequirementAttachmentEntity patch = new RequirementAttachmentEntity();
        patch.setUploadStatus(status.name());
        patch.setUpdatedAt(Instant.now());
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_ATTACHMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_ATTACHMENT_ENTITY.STORAGE_KEY.eq(storageKey));
        return requirementAttachmentMapper.updateByQuery(patch, true, wrapper);
    }

    @Override
    public int delete(long tenantId, long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_ATTACHMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_ATTACHMENT_ENTITY.ID.eq(id));
        return requirementAttachmentMapper.deleteByQuery(wrapper);
    }

    @Override
    public Optional<RequirementAttachment> findById(long tenantId, long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_ATTACHMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_ATTACHMENT_ENTITY.ID.eq(id));
        return Optional.ofNullable(requirementAttachmentMapper.selectOneByQuery(wrapper))
                .map(RequirementAttachmentRepositoryImpl::toDomain);
    }

    @Override
    public List<RequirementAttachment> listByRequirement(long tenantId, long requirementId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_ATTACHMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_ATTACHMENT_ENTITY.REQUIREMENT_ID.eq(requirementId))
                .orderBy(REQUIREMENT_ATTACHMENT_ENTITY.CREATED_AT.asc(),
                        REQUIREMENT_ATTACHMENT_ENTITY.ID.asc());
        return requirementAttachmentMapper.selectListByQuery(wrapper).stream()
                .map(RequirementAttachmentRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public int countByRequirement(long tenantId, long requirementId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(REQUIREMENT_ATTACHMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(REQUIREMENT_ATTACHMENT_ENTITY.REQUIREMENT_ID.eq(requirementId));
        return (int) requirementAttachmentMapper.selectCountByQuery(wrapper);
    }

    private static RequirementAttachmentEntity toEntity(RequirementAttachment attachment) {
        RequirementAttachmentEntity entity = new RequirementAttachmentEntity();
        entity.setId(attachment.id());
        entity.setTenantId(attachment.tenantId());
        entity.setRequirementId(attachment.requirementId());
        entity.setFileName(attachment.fileName().value());
        entity.setFileSize(attachment.fileSize());
        entity.setContentType(attachment.contentType());
        entity.setStorageKey(attachment.storageKey().value());
        entity.setUploadStatus(attachment.uploadStatus().name());
        entity.setCreatedAt(attachment.createdAt());
        entity.setCreatedBy(attachment.createdBy());
        entity.setUpdatedAt(attachment.updatedAt());
        entity.setUpdatedBy(attachment.updatedBy());
        return entity;
    }

    private static RequirementAttachment toDomain(RequirementAttachmentEntity entity) {
        return new RequirementAttachment(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getRequirementId() == null ? 0L : entity.getRequirementId(),
                new AttachmentFileName(entity.getFileName()),
                entity.getFileSize() == null ? 0L : entity.getFileSize(),
                entity.getContentType(),
                new StorageKey(entity.getStorageKey()),
                AttachmentStatus.valueOf(entity.getUploadStatus()),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
