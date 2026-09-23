package com.nexora.task.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 任务评论持久化实体，对应 {@code project.task_comment}（{@code V801__task_collaboration.sql}）。
 *
 * <p><strong>软删除</strong>：{@code deleted_at} / {@code deleted_by} 两个字段必须
 * 同时为空或同时非空（库层 {@code ck_task_comment_deleted_consistency} 是同一条规则）。
 * 列表查询排除已删除的行，但 {@code findById} 不排除——命令服务需要用它区分
 * 「不存在」（404）与「已删除」（409）。
 *
 * <p>{@code parent_comment_id} 只指向顶层评论（库层无法表达「父的父必须为 NULL」，
 * 由应用层校验）。
 */
@Table(value = "task_comment", schema = "project")
public class TaskCommentEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Long tenantId;

    private Long taskId;

    /** Markdown 纯文本，≤ 4000 字符。 */
    private String content;

    /** 回复的顶层评论，{@code null} = 顶层评论。 */
    private Long parentCommentId;

    private Instant createdAt;

    private String createdBy;

    private Instant deletedAt;

    private String deletedBy;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public Long getTaskId() {
        return taskId;
    }

    public void setTaskId(Long taskId) {
        this.taskId = taskId;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public Long getParentCommentId() {
        return parentCommentId;
    }

    public void setParentCommentId(Long parentCommentId) {
        this.parentCommentId = parentCommentId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }

    public String getDeletedBy() {
        return deletedBy;
    }

    public void setDeletedBy(String deletedBy) {
        this.deletedBy = deletedBy;
    }
}
