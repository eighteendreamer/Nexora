package com.nexora.task.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;
import java.time.Instant;
import java.util.Objects;

/**
 * 任务评论（独立聚合，<strong>软删除</strong>）。
 *
 * <p><strong>为什么是独立聚合</strong>（{@code 02-domain-model.md} §1.1）：评论是
 * <strong>追加式</strong>的协作痕迹，数量无上限，不能装进主体聚合
 * （否则加载任务详情要拖出几千条评论）；且它有自己的删除语义与权限点
 * （{@code task:comment:delete}）。
 *
 * <p><strong>为什么软删除</strong>（{@code 02-domain-model.md} §4.2）：
 * 讨论的上下文会因删除而断裂（「@张三 这个方案我不同意」被删后，
 * 后面「同意张三」的回复会变得莫名其妙）；且审计里记了 {@code task.comment.delete}，
 * 物理删除会让<strong>审计指向一个不存在的 id</strong>。
 *
 * <p><strong>只支持一级回复</strong>：{@code parentCommentId} 只能指向
 * <strong>顶层评论</strong>（{@code parentCommentId IS NULL} 的行）。
 * 库层无法表达「父的父必须为 NULL」（CHECK 看不到另一行）→ 应用层校验
 * （{@link #isTopLevel()} 供命令服务判定），查询时用
 * {@code COALESCE(parent_comment_id, id)} 分组。
 *
 * @param id              主键，未持久化时为 {@code null}
 * @param tenantId        租户标识
 * @param taskId          所属任务
 * @param content         内容（Markdown 纯文本）
 * @param parentCommentId 回复的顶层评论，{@code null} = 顶层评论
 * @param createdAt       创建时间
 * @param createdBy       创建人（账号标识），可为 {@code null}
 * @param deletedAt       软删除时间，未删除时为 {@code null}
 * @param deletedBy       软删除操作人，未删除时为 {@code null}
 */
public record TaskComment(
        Long id,
        long tenantId,
        long taskId,
        CommentContent content,
        Long parentCommentId,
        Instant createdAt,
        String createdBy,
        Instant deletedAt,
        String deletedBy) {

    /**
     * 构造评论并校验不变式。
     *
     * @throws NexoraException 必填字段缺失，或软删除的两个字段不一致
     */
    public TaskComment {
        Objects.requireNonNull(content, "评论内容不能为空");
        if (tenantId <= 0 || taskId <= 0) {
            throw new NexoraException(
                    TaskErrorCode.TASK_COMMENT_NOT_FOUND,
                    "评论必须归属某个租户与任务：tenantId=" + tenantId + "、taskId=" + taskId);
        }
        if ((deletedAt == null) != (deletedBy == null)) {
            // 库层 ck_task_comment_deleted_consistency 同一条规则
            throw new NexoraException(
                    TaskErrorCode.TASK_COMMENT_NOT_FOUND,
                    "软删除时间与操作人必须同时成立或同时不成立");
        }
    }

    /**
     * 新建评论（未删除）。
     *
     * @param tenantId        租户标识
     * @param taskId          所属任务
     * @param content         内容
     * @param parentCommentId 回复的顶层评论，可为 {@code null}
     * @param createdBy       创建人账号标识，可为 {@code null}
     * @return 新评论
     */
    public static TaskComment create(
            long tenantId,
            long taskId,
            CommentContent content,
            Long parentCommentId,
            String createdBy) {
        return new TaskComment(
                null, tenantId, taskId, content, parentCommentId,
                Instant.now(), createdBy, null, null);
    }

    /**
     * 软删除（<strong>先校验后副作用</strong>）。
     *
     * @param operator 操作人账号标识
     * @param now      操作时间
     * @return 删除后的评论
     * @throws NexoraException 评论已删除
     */
    public TaskComment softDelete(String operator, Instant now) {
        if (isDeleted()) {
            // 对已删除的评论再次操作 → 409，而不是「静默成功」
            throw new NexoraException(TaskErrorCode.TASK_COMMENT_NOT_FOUND, "评论已删除");
        }
        return new TaskComment(
                id, tenantId, taskId, content, parentCommentId,
                createdAt, createdBy, now, operator);
    }

    /**
     * 是否已软删除。
     *
     * @return 已删除返回 {@code true}
     */
    public boolean isDeleted() {
        return deletedAt != null;
    }

    /**
     * 是否为顶层评论（可被回复）。
     *
     * <p>命令服务在「回复评论」时用它校验「父评论必须是一级」——回复的回复会被拒绝
     * （{@code TASK_COMMENT_REPLY_DEPTH}）。
     *
     * @return 顶层返回 {@code true}
     */
    public boolean isTopLevel() {
        return parentCommentId == null;
    }
}
