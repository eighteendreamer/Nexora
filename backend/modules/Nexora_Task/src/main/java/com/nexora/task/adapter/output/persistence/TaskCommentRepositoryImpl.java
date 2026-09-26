package com.nexora.task.adapter.output.persistence;

import static com.nexora.task.adapter.output.persistence.entity.table.TaskCommentEntityTableDef.TASK_COMMENT_ENTITY;

import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryMethods;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.task.adapter.output.persistence.entity.TaskCommentEntity;
import com.nexora.task.adapter.output.persistence.mapper.TaskCommentMapper;
import com.nexora.task.domain.model.CommentContent;
import com.nexora.task.domain.model.TaskComment;
import com.nexora.task.domain.repository.TaskCommentRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 任务评论仓储实现（MyBatis-Flex）。
 *
 * <p>所有方法都带 {@code tenant_id}，不提供「不带租户查全部」的重载。
 *
 * <p><strong>软删除</strong>：{@link #softDelete} 只改 {@code deleted_at} /
 * {@code deleted_by}，并额外要求 {@code deleted_at IS NULL}——于是重复删除返回 0 行
 * （调用方映射为 409），而不是把删除时间覆盖成「最后一次删除的时间」。
 *
 * <p><strong>列表按 {@code COALESCE(parent_comment_id, id)} 分组</strong>：
 * 顶层评论的 {@code parent_comment_id} 为 {@code null}，用自身 id 作为分组键；
 * 回复用它指向的顶层评论 id 作为分组键。同一分组内按 {@code created_at ASC} 排序，
 * 于是「顶层评论 + 它的所有回复」自然相邻。
 *
 * <p>{@link #findById} <strong>刻意不排除已软删除的行</strong>：命令服务需要用它
 * 区分「不存在」（404）与「已删除」（409）。
 *
 * <p>{@link #listByTask} <strong>同样不排除已软删除的行</strong>：被删评论要作为
 * 「占位行」出现在列表里（{@code content} 由应用层置空），否则它下面的回复会失去父、
 * 变成无源的顶层项。占位行<strong>计入 {@code pageSize} 与 {@code total}</strong>——
 * 与「{@code total} 含被删除的评论」这一契约表述自然一致，也避免了
 * 「先分页可见行、再补占位行」这种会让分页口径出现第二份实现的做法。
 * （改动前本方法带有 {@code deleted_at IS NULL} 条件，导致应用层的占位分支是死代码。）
 */
@Repository
public class TaskCommentRepositoryImpl implements TaskCommentRepository {

    private final TaskCommentMapper taskCommentMapper;

    /**
     * 构造仓储实现。
     *
     * @param taskCommentMapper 评论 Mapper
     */
    public TaskCommentRepositoryImpl(TaskCommentMapper taskCommentMapper) {
        this.taskCommentMapper = taskCommentMapper;
    }

    @Override
    public TaskComment insert(TaskComment comment) {
        TaskCommentEntity entity = toEntity(comment);
        taskCommentMapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public int softDelete(long tenantId, long id, String operatorId, Instant at) {
        TaskCommentEntity patch = new TaskCommentEntity();
        patch.setDeletedAt(at);
        patch.setDeletedBy(operatorId);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_COMMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_COMMENT_ENTITY.ID.eq(id))
                // 已删除的行不再参与更新：影响 0 行 → 调用方给出
                // TASK_COMMENT_NOT_FOUND（409），而不是「静默成功」
                .and(TASK_COMMENT_ENTITY.DELETED_AT.isNull());
        return taskCommentMapper.updateByQuery(patch, true, wrapper);
    }

    @Override
    public Optional<TaskComment> findById(long tenantId, long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_COMMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_COMMENT_ENTITY.ID.eq(id));
        return Optional.ofNullable(taskCommentMapper.selectOneByQuery(wrapper))
                .map(TaskCommentRepositoryImpl::toDomain);
    }

    @Override
    public PageSlice<TaskComment> listByTask(
            long tenantId, long taskId, int pageNumber, int pageSize) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TASK_COMMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(TASK_COMMENT_ENTITY.TASK_ID.eq(taskId))
                // 软删除的行**要**出现在列表里：它与 `total` 一起构成「占位行」，
                // 让被删评论的回复仍有父可比对，上下文不断裂
                // （04-api-contract.md §6.1：「total 含被删除的评论」）。
                // content 的清空由应用层的 toView 承担，仓储只负责把行取出来。
                .orderBy(
                        QueryMethods.coalesce(
                                TASK_COMMENT_ENTITY.PARENT_COMMENT_ID,
                                TASK_COMMENT_ENTITY.ID).asc(),
                        TASK_COMMENT_ENTITY.CREATED_AT.asc(),
                        TASK_COMMENT_ENTITY.ID.asc());
        // paginate 的 count 查询会自动去掉 ORDER BY（MyBatis-Flex 默认开启
        // optimizeCountQuery），因此按函数列排序不会让计数语句变成非法 SQL
        Page<TaskCommentEntity> page =
                taskCommentMapper.paginate(pageNumber, pageSize, wrapper);
        List<TaskComment> comments = page.getRecords().stream()
                .map(TaskCommentRepositoryImpl::toDomain)
                .toList();
        return new PageSlice<>(comments, page.getTotalRow(), pageNumber, pageSize);
    }

    private static TaskCommentEntity toEntity(TaskComment comment) {
        TaskCommentEntity entity = new TaskCommentEntity();
        entity.setId(comment.id());
        entity.setTenantId(comment.tenantId());
        entity.setTaskId(comment.taskId());
        entity.setContent(comment.content().value());
        entity.setParentCommentId(comment.parentCommentId());
        entity.setCreatedAt(comment.createdAt());
        entity.setCreatedBy(comment.createdBy());
        entity.setDeletedAt(comment.deletedAt());
        entity.setDeletedBy(comment.deletedBy());
        return entity;
    }

    private static TaskComment toDomain(TaskCommentEntity entity) {
        return new TaskComment(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getTaskId() == null ? 0L : entity.getTaskId(),
                new CommentContent(entity.getContent()),
                entity.getParentCommentId(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getDeletedAt(),
                entity.getDeletedBy());
    }
}
