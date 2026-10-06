package com.nexora.resource.domain.event;

import java.time.Instant;

/**
 * 用户确认 / 取消「应用 → 项目」的关联（{@code 06-event-contract.md} §3.2）。
 *
 * <h2>⚠️⚠️ 它是「用户的决定」的<u>唯一出口</u></h2>
 * <p>{@code 02-domain-model} §3.1：「平台的建议」<strong>不落库</strong> ——
 * 因此「平台推的」与「用户选的」在库里<strong>没有区别标志</strong>
 * （只有 {@code project_id} + {@code confirmed_at}）。
 * <p>⚠️ 本事件是<strong>唯一</strong>能表达「这是一次用户操作」的地方 ——
 * 订阅方（如 M15 部署）据此知道「这个关联是人定的，不是平台猜的」。
 *
 * <h2>⚠️⚠️ 字段名是 {@code action} 而不是 {@code linkSource}</h2>
 * <p>它表示<strong>这次操作的性质</strong>（{@code CONFIRMED} / {@code UNCONFIRMED}），
 * 而不是<strong>操作后的状态</strong>。
 * <p>⚠️ 而且 {@code linkSource} 这个概念已经被 {@code 02-domain-model} §3.1
 * <strong>整个去掉了</strong>（建议不落库 → 不需要区分「推的」与「选的」）。
 *
 * <h2>⚠️ {@code oldProjectId} / {@code newProjectId} 都可为 {@code null}</h2>
 * <p>三种组合都有意义：
 * <ul>
 *   <li>{@code null → 7}：首次关联；</li>
 *   <li>{@code 7 → 9}：改关联；</li>
 *   <li>{@code 7 → null}：取消关联。</li>
 * </ul>
 * <p>⚠️ <strong>{@code null → null} 不可能</strong> ——
 * 两个端点要么带 {@code projectId}（{@code PUT}），要么清空它（{@code DELETE}），
 * 不存在「什么都没变」的调用。
 *
 * @param tenantId      租户标识
 * @param serverId      服务器标识
 * @param applicationId 应用标识
 * @param appKey        应用身份（{@code compose:dify}）
 * @param action        {@code CONFIRMED} / {@code UNCONFIRMED}
 * @param oldProjectId  原项目（**可为 {@code null}**）
 * @param newProjectId  新项目（**可为 {@code null}** —— 取消关联）
 * @param operatedBy    操作人
 * @param occurredAt    发生时间
 */
public record ResourceApplicationLinkedEvent(
        long tenantId,
        long serverId,
        long applicationId,
        String appKey,
        String action,
        Long oldProjectId,
        Long newProjectId,
        String operatedBy,
        Instant occurredAt) {
}
