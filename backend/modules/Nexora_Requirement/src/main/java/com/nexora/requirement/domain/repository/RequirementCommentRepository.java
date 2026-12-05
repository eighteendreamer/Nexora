package com.nexora.requirement.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.requirement.domain.model.RequirementComment;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * 需求评论仓储。
 *
 * <p>所有方法显式带 {@code tenantId}，不提供「不带租户查全部」的重载。
 *
 * <p><strong>评论列表按 {@code COALESCE(parent_comment_id, id)} 分组</strong>
 * （{@code 02-domain-model.md} §4.3）：顶层评论的 {@code parent_comment_id} 为
 * {@code null}，用自身 id 作为分组键；回复用它指向的顶层评论 id 作为分组键。
 * 同一分组内按 {@code created_at ASC} 排序，于是「顶层评论 + 它的所有回复」自然相邻。
 *
 * <p><strong>软删除的行不出现在列表里</strong>（{@code deleted_at IS NULL}），
 * 但它的存在使「该评论已删除」这个占位可以被渲染——因此仓储提供
 * {@link #findById} 让命令服务能区分「不存在」与「已删除」
 * （两者的错误码不同：404 vs 409）。
 */
public interface RequirementCommentRepository {

    /**
     * 插入评论。
     *
     * @param comment 评论（{@code id} 为空）
     * @return 插入后的评论（含生成的标识）
     */
    RequirementComment insert(RequirementComment comment);

    /**
     * 软删除（只改 {@code deleted_at} / {@code deleted_by}）。
     *
     * @param tenantId   租户标识
     * @param id         评论标识
     * @param operatorId 操作人账号标识
     * @param at         删除时间
     * @return 影响行数（0 表示评论不存在或已删除）
     */
    int softDelete(long tenantId, long id, String operatorId, Instant at);

    /**
     * 按标识查询（含已软删除的行）。
     *
     * @param tenantId 租户标识
     * @param id       评论标识
     * @return 评论，不存在时为空
     */
    Optional<RequirementComment> findById(long tenantId, long id);

    /**
     * 某需求的评论分页（不含已软删除的行）。
     *
     * @param tenantId      租户标识
     * @param requirementId 需求标识
     * @param pageNumber    页码，从 1 开始
     * @param pageSize      每页条数
     * @return 评论分页
     */
    PageSlice<RequirementComment> listByRequirement(
            long tenantId, long requirementId, int pageNumber, int pageSize);

    /**
     * 按需求批量统计未软删除评论数（单次 {@code GROUP BY requirement_id}，消除列表页 N+1）。
     *
     * @param tenantId       租户标识
     * @param requirementIds 需求标识集合，为空时返回空映射
     * @return 需求标识 → 评论数
     */
    Map<Long, Long> countByRequirements(long tenantId, Collection<Long> requirementIds);
}
