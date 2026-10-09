package com.nexora.task.adapter.output.persistence;

import static com.nexora.task.adapter.output.persistence.entity.table.TaskAttachmentEntityTableDef.TASK_ATTACHMENT_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.task.adapter.output.persistence.entity.TaskAttachmentEntity;
import com.nexora.task.adapter.output.persistence.mapper.TaskAttachmentMapper;
import com.nexora.task.domain.model.AttachmentFileName;
import com.nexora.task.domain.model.StorageKey;
import com.nexora.task.domain.model.TaskAttachment;
import com.nexora.task.domain.model.UploadStatus;
import com.nexora.task.domain.repository.TaskAttachmentRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 任务附件仓储实现（MyBatis-Flex）。
 *
 * <p>所有方法都带 {@code tenant_id}。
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
public class TaskAttachmentRepositoryImpl implements TaskAttachmentRepository {

    private final TaskAttachmentMapper taskAttachmentMapper;

    /**
     * 构造仓储实现。
     *
     * @param taskAttachmentMapper 附件 Mapper
     */
    public TaskAttachmentRepositoryImpl(TaskAttachmentMapper taskAttachmentMapper) {
        this.taskAttachmentMapper = taskAttachmentMapper;
    }

    @Override
    public TaskAttachment insert(TaskAttachment attachment) {
        TaskAttachmentEntity entity = toEntity(attachment);
        taskAttachmentMapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public int updateStatus(long tenantId, long id, UploadStatus status) {
        TaskAttachmentEntity patch = new TaskAttachmentEntity();
        patch.setUploadStatus(status.name());
        patch.setUpdatedAt(Instant.now());
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_ATTACHMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_ATTACHMENT_ENTITY.ID.eq(id));
        return taskAttachmentMapper.updateByQuery(patch, true, wrapper);
    }

    @Override
    public int updateStatusByStorageKey(long tenantId, String storageKey, UploadStatus status) {
        // ⚠️ 与 updateStatus 同一个形状，只是把「按 id」换成「按 storage_key」——
        //    事件载荷里只有 key（Nexora_Storage/06-event-contract.md §3.1）。
        //    ⚠️ 天然幂等：重复执行时第二次影响 0 行（§6.3）。
        TaskAttachmentEntity patch = new TaskAttachmentEntity();
        patch.setUploadStatus(status.name());
        patch.setUpdatedAt(Instant.now());
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_ATTACHMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_ATTACHMENT_ENTITY.STORAGE_KEY.eq(storageKey));
        return taskAttachmentMapper.updateByQuery(patch, true, wrapper);
    }

    @Override
    public int delete(long tenantId, long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_ATTACHMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_ATTACHMENT_ENTITY.ID.eq(id));
        return taskAttachmentMapper.deleteByQuery(wrapper);
    }

    @Override
    public Optional<TaskAttachment> findById(long tenantId, long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_ATTACHMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_ATTACHMENT_ENTITY.ID.eq(id));
        return Optional.ofNullable(taskAttachmentMapper.selectOneByQuery(wrapper))
                .map(TaskAttachmentRepositoryImpl::toDomain);
    }

    @Override
    public List<TaskAttachment> listByTask(long tenantId, long taskId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_ATTACHMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_ATTACHMENT_ENTITY.TASK_ID.eq(taskId))
                .orderBy(TASK_ATTACHMENT_ENTITY.CREATED_AT.asc(),
                        TASK_ATTACHMENT_ENTITY.ID.asc());
        return taskAttachmentMapper.selectListByQuery(wrapper).stream()
                .map(TaskAttachmentRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public int countByTask(long tenantId, long taskId) {
        // ★ 不带 ORDER BY 的计数 wrapper（M05 的 O-26 教训）
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_ATTACHMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_ATTACHMENT_ENTITY.TASK_ID.eq(taskId));
        return (int) taskAttachmentMapper.selectCountByQuery(wrapper);
    }

    private static TaskAttachmentEntity toEntity(TaskAttachment attachment) {
        TaskAttachmentEntity entity = new TaskAttachmentEntity();
        entity.setId(attachment.id());
        entity.setTenantId(attachment.tenantId());
        entity.setTaskId(attachment.taskId());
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

    private static TaskAttachment toDomain(TaskAttachmentEntity entity) {
        return new TaskAttachment(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getTaskId() == null ? 0L : entity.getTaskId(),
                new AttachmentFileName(entity.getFileName()),
                entity.getFileSize() == null ? 0L : entity.getFileSize(),
                entity.getContentType(),
                new StorageKey(entity.getStorageKey()),
                UploadStatus.valueOf(entity.getUploadStatus()),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
