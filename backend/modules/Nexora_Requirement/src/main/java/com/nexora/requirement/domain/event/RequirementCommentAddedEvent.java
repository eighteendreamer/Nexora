package com.nexora.requirement.domain.event;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 需求评论添加事件。
 *
 * <p>预期订阅方：M19（@ 提及的通知）。<strong>当前无订阅方</strong>。
 *
 * <p><strong>载荷里没有评论内容</strong>（{@code 06-event-contract.md} §3.4 禁令 1 的延伸）：
 * 评论上限 4000 字符，且它是用户自由输入——可能含对个人的评价、
 * 粘贴的凭据、或其它不该进日志与 MQ 的内容。需要内容的订阅方回查评论列表接口，
 * 而回查会走可见性校验。
 *
 * <p><strong>{@code mentionedUserIds} 是本事件存在的核心理由</strong>：
 * 通知方（M19）需要知道「该通知谁」。若载荷里只有 {@code requirementId} 与
 * {@code commentId}，M19 就必须拉取全部评论正文并自己解析 @ 语法——
 * 那等于让每个订阅方各写一遍提及解析器，而解析规则一旦不一致，
 * 就会出现「有人被通知了两次、有人一次都没被通知」，且这类问题不会报错。
 *
 * <p><strong>{@code mentionedUserIds} 用 {@code List<String>} 而不是 {@code long}</strong>：
 * 账号标识在审计与变更记录里一律是字符串（{@code operator_id}，
 * 见 {@code 02-domain-model.md} §2.1），本事件的操作人也用 {@code String}。
 * 两者必须同源，否则通知方要维护两套标识映射。
 * 列表<strong>不可为 {@code null}</strong>，无提及时传<strong>空列表</strong>——
 * 「没有提及」与「忘了传」必须是两种可区分的状态。
 *
 * <p><strong>诚实说明</strong>：提及解析发生在<strong>应用层</strong>（命令服务），
 * 不在本事件里，也不在领域模型里（领域模型只存评论正文）。
 * 本 record 只负责把解析结果搬运给订阅方。
 *
 * @param tenantId         租户标识
 * @param requirementId    需求标识
 * @param commentId        评论标识
 * @param parentCommentId  父评论标识，{@code null} 表示顶层评论
 * @param mentionedUserIds 被 @ 提及的账号标识列表（不可为空，无提及时为空列表）
 * @param operatorId       操作人的账号标识
 * @param occurredAt       事件发生时间
 */
public record RequirementCommentAddedEvent(
        long tenantId,
        long requirementId,
        long commentId,
        Long parentCommentId,
        List<String> mentionedUserIds,
        String operatorId,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段，并把提及列表复制为不可变列表。
     *
     * @throws NullPointerException 提及列表 / 操作人 / 发生时间为空
     */
    public RequirementCommentAddedEvent {
        Objects.requireNonNull(mentionedUserIds, "提及列表不能为空（无提及时传空列表）");
        mentionedUserIds = List.copyOf(mentionedUserIds);
        Objects.requireNonNull(operatorId, "操作人不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
