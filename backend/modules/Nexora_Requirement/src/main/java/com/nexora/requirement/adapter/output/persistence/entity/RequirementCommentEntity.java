package com.nexora.requirement.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 需求评论持久化实体，对应 {@code project.requirement_comment}。
 *
 * <p><strong>软删除</strong>：{@code deletedAt} / {@code deletedBy} 必须同时有值或同时为空
 * （库层 {@code ck_requirement_comment_deleted_consistency}）。因此「删除」是一次
 * {@code UPDATE}，而不是 {@code DELETE}——物理删除会让讨论上下文断裂，
 * 且审计里的 {@code requirement.comment.delete} 会指向一个不存在的 id。
 *
 * <p><strong>只支持一级回复</strong>：{@code parentCommentId} 只能指向顶层评论
 * （{@code parent_comment_id IS NULL} 的行）。库层 CHECK 看不到另一行，
 * 无法表达「父的父必须为 NULL」，该判定由命令服务承担；查询侧用
 * {@code COALESCE(parent_comment_id, id)} 分组让「顶层评论 + 它的回复」自然相邻。
 *
 * <p><strong>没有 {@code updatedAt} / {@code updatedBy}</strong>：评论要么被追加、
 * 要么被软删除，内容本身不可编辑，因此不存在「更新人」这个概念。
 */
@Table(value = "requirement_comment", schema = "project")
public class RequirementCommentEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Long tenantId;

    private Long requirementId;

    /** Markdown 纯文本，≤ 4000 字符。 */
    private String content;

    /** 回复的顶层评论；{@code null} = 顶层评论。 */
    private Long parentCommentId;

    private Instant createdAt;

    private String createdBy;

    /** 软删除时间；与 {@code deletedBy} 同时成立或同时不成立。 */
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

    public Long getRequirementId() {
        return requirementId;
    }

    public void setRequirementId(Long requirementId) {
        this.requirementId = requirementId;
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
