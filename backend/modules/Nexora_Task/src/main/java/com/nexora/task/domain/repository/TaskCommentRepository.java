package com.nexora.task.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.task.domain.model.TaskComment;
import java.time.Instant;
import java.util.Optional;

/**
 * 任务评论仓储。
 *
 * <p>所有方法显式带 {@code tenantId}，不提供「不带租户查全部」的重载。
 *
 * <p><strong>评论列表按 {@code COALESCE(parent_comment_id, id)} 分组</strong>：
 * 顶层评论的 {@code parent_comment_id} 为 {@code null}，用自身 id 作为分组键；
 * 回复用它指向的顶层评论 id 作为分组键。同一分组内按 {@code created_at ASC} 排序，
 * 于是「顶层评论 + 它的所有回复」自然相邻。
 *
 * <p><strong>软删除的行不出现在列表里</strong>（{@code deleted_at IS NULL}），
 * 但它的存在使「该评论已删除」这个占位可以被渲染——因此仓储提供
 * {@link #findById} 让命令服务能区分「不存在」与「已删除」。
 */
public interface TaskCommentRepository {

    /**
     * 插入评论。
     *
     * @param comment 评论（{@code id} 为空）
     * @return 插入后的评论（含生成的标识）
     */
    TaskComment insert(TaskComment comment);

    /**
     * 软删除（只改 {@code deleted_at} / {@code deleted_by}）。
     *
     * <p>实现必须额外要求 {@code deleted_at IS NULL}——于是重复删除返回 0 行
     * （调用方映射为 409），而不是把删除时间覆盖成「最后一次删除的时间」。
     *
     * @param tenantId   租户标识
     * @param id         评论标识
     * @param operatorId 操作人账号标识
     * @param at         删除时间
     * @return 影响行数（0 表示评论不存在或已删除）
     */
    int softDelete(long tenantId, long id, String operatorId, Instant at);

    /**
     * 按标识查询（<strong>含已软删除的行</strong>）。
     *
     * @param tenantId 租户标识
     * @param id       评论标识
     * @return 评论，不存在时为空
     */
    Optional<TaskComment> findById(long tenantId, long id);

    /**
     * 某任务的评论分页（不含已软删除的行）。
     *
     * @param tenantId   租户标识
     * @param taskId     任务标识
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数
     * @return 评论分页
     */
    PageSlice<TaskComment> listByTask(long tenantId, long taskId, int pageNumber, int pageSize);
}
