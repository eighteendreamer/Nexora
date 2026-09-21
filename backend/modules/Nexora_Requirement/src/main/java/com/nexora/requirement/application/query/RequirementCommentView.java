package com.nexora.requirement.application.query;

import java.time.Instant;
import java.util.List;

/**
 * 需求评论读模型（一级回复<strong>内联</strong>在顶层评论里）。
 *
 * <p>对应 {@code 04-api-contract.md} §6.1。
 *
 * <table border="1">
 *   <caption>两个容易误读的约定</caption>
 *   <tr><th>项</th><th>说明</th></tr>
 *   <tr><td>分页单位</td>
 *       <td>分页的单位是<strong>顶层评论</strong>（不是所有评论），因此
 *           {@code PageResult.total} 是<strong>顶层评论数</strong></td></tr>
 *   <tr><td>{@code deleted} 与 {@code content}</td>
 *       <td>{@code deleted = true} 时 {@code content} 为 {@code null}——
 *           软删除的评论显示为「该评论已删除」占位（{@code 02-domain-model.md} §4.2）</td></tr>
 * </table>
 *
 * <p><strong>为什么 {@code deleted} 恒为 {@code false}</strong>：仓储的列表查询
 * 已经排除了软删除的行（它的存在只为让「该评论已删除」这个占位可以被渲染，
 * 而那由 {@code findById} 承担）。保留该字段是为了让响应形状在将来
 * 「需要显示占位」时不必做破坏性变更。
 *
 * @param id              评论标识
 * @param content         评论正文；已删除时为 {@code null}
 * @param parentCommentId 父评论标识，可为 {@code null}
 * @param authorId        作者账号标识，可为 {@code null}
 * @param authorName      作者姓名，解析不到时为 {@code null}（前端显示 {@code #<authorId>}）
 * @param deleted         是否已软删除
 * @param createdAt       创建时间
 * @param replies         一级回复
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record RequirementCommentView(
        Long id,
        String content,
        Long parentCommentId,
        String authorId,
        String authorName,
        boolean deleted,
        Instant createdAt,
        List<RequirementCommentView> replies) {

    /**
     * 构造读模型并归一回复列表。
     */
    public RequirementCommentView {
        replies = replies == null ? List.of() : List.copyOf(replies);
    }
}
