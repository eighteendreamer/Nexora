package com.nexora.notification.adapter.input.web.dto;

/**
 * 未读数（{@code 04-api-contract} §2.1 端点 5，顶栏红点）。
 *
 * <p>⚠️ 包成一个对象而不是裸数字：裸 {@code 5} 在响应里没有名字，
 * 而前端要能一眼看出「这个数是未读数」。
 *
 * @param unread 未读条数
 */
public record UnreadCountResponse(long unread) {
}
