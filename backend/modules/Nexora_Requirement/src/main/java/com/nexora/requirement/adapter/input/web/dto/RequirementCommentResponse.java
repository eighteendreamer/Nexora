package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.query.RequirementCommentView;
import java.time.Instant;
import java.util.List;

/**
 * 评论响应（顶层评论内联其一级回复）。
 *
 * <p>对应 {@code 04-api-contract.md} §6.1 与 §6.2。
 *
 * <p><strong>{@code replies} 内联在顶层评论里</strong>：与「一级回复」的领域模型
 * 一致。分页单位与 {@code total} 的语义偏差见
 * {@code RequirementCommentQueryService} 的类注释（当前实现按仓储的能力
 * 对全部未删除评论分页，{@code total} 因此是评论总数而非顶层评论数）。
 *
 * @param id              评论标识
 * @param content         评论内容，可为 {@code null}（已删除的评论）
 * @param parentCommentId 父评论标识，顶层评论为 {@code null}
 * @param authorId        作者账号标识，可为 {@code null}
 * @param authorName      作者姓名，解析不到时为 {@code null}
 * @param deleted         是否已软删除
 * @param createdAt       创建时间
 * @param replies         一级回复（空数组表示无回复）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record RequirementCommentResponse(
        Long id,
        String content,
        Long parentCommentId,
        String authorId,
        String authorName,
        boolean deleted,
        Instant createdAt,
        List<RequirementCommentResponse> replies) {

    /**
     * 由读模型递归转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static RequirementCommentResponse from(RequirementCommentView view) {
        return new RequirementCommentResponse(
                view.id(),
                view.content(),
                view.parentCommentId(),
                view.authorId(),
                view.authorName(),
                view.deleted(),
                view.createdAt(),
                view.replies().stream().map(RequirementCommentResponse::from).toList());
    }
}
