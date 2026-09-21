package com.nexora.requirement.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;
import java.time.Instant;
import java.util.Objects;

/**
 * 需求评论（独立聚合，<strong>软删除</strong>）。
 *
 * <p><strong>为什么是独立聚合</strong>：评论是<strong>追加式</strong>的协作痕迹，
 * 数量无上限，不能装进主体聚合（否则加载需求详情要拖出几千条评论）。
 * 与 M06 的 {@code ProjectMember} 同一理由。
 *
 * <p><strong>为什么软删除</strong>（决策 D30）：
 *
 * <table border="1">
 *   <caption>物理删除的后果</caption>
 *   <tr><th>理由</th><th>说明</th></tr>
 *   <tr><td>讨论的上下文会断裂</td>
 *       <td>「@张三 这个方案我不同意」被删后，后面「同意张三」的回复会变得莫名其妙</td></tr>
 *   <tr><td>审计与变更记录可对照</td>
 *       <td>审计里记了 {@code requirement.comment.delete}，若评论行被物理删除，
 *           审计指向一个不存在的 id</td></tr>
 * </table>
 *
 * <p>软删除的表现：列表里显示为「该评论已删除」（占位），内容不返回。
 *
 * <p><strong>只支持一级回复</strong>（决策 D29）：{@code parentCommentId} 只能指向
 * <strong>顶层评论</strong>（{@code parentCommentId IS NULL} 的行）。回复的回复仍然挂在
 * 同一个顶层评论下、按时间排序。库层无法表达「父的父必须为 NULL」（CHECK 看不到另一行），
 * 因此由命令服务校验，查询时用 {@code COALESCE(parent_comment_id, id)} 分组。
 *
 * @param id              主键，未持久化时为 {@code null}
 * @param tenantId        租户标识
 * @param requirementId   所属需求
 * @param content         内容（Markdown 纯文本）
 * @param parentCommentId 回复的顶层评论，{@code null} = 顶层评论
 * @param createdAt       创建时间
 * @param createdBy       创建人（账号标识），可为 {@code null}
 * @param deletedAt       软删除时间，未删除时为 {@code null}
 * @param deletedBy       软删除操作人，未删除时为 {@code null}
 */
public record RequirementComment(
        Long id,
        long tenantId,
        long requirementId,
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
    public RequirementComment {
        Objects.requireNonNull(content, "评论内容不能为空");
        if (tenantId <= 0 || requirementId <= 0) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_COMMENT_NOT_FOUND,
                    "评论必须归属某个租户与需求：tenantId=" + tenantId
                            + "、requirementId=" + requirementId);
        }
        if ((deletedAt == null) != (deletedBy == null)) {
            // 库层 ck_requirement_comment_deleted_consistency 同一条规则
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_COMMENT_DELETED,
                    "软删除时间与操作人必须同时成立或同时不成立");
        }
    }

    /**
     * 新建评论（未删除）。
     *
     * @param tenantId        租户标识
     * @param requirementId   所属需求
     * @param content         内容
     * @param parentCommentId 回复的顶层评论，可为 {@code null}
     * @param createdBy       创建人账号标识，可为 {@code null}
     * @return 新评论
     */
    public static RequirementComment create(
            long tenantId,
            long requirementId,
            CommentContent content,
            Long parentCommentId,
            String createdBy) {
        return new RequirementComment(
                null, tenantId, requirementId, content, parentCommentId,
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
    public RequirementComment softDelete(String operator, Instant now) {
        if (isDeleted()) {
            // 对已删除的评论再次操作 → 409，而不是「静默成功」
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_COMMENT_DELETED, "评论已删除");
        }
        return new RequirementComment(
                id, tenantId, requirementId, content, parentCommentId,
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
     * <p>命令服务在「回复评论」时用它校验「父评论必须是一级」——回复的回复会被拒绝。
     *
     * @return 顶层返回 {@code true}
     */
    public boolean isTopLevel() {
        return parentCommentId == null;
    }
}
