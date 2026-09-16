package com.nexora.iam.adapter.input.web.dto;

/**
 * 登录响应中的用户摘要。
 *
 * <p><strong>不含任何密码字段</strong>（{@code 04-api-contract.md} §1.2）。
 *
 * @param id          用户标识
 * @param username    登录名
 * @param displayName 显示名
 */
public record UserBriefResponse(long id, String username, String displayName) {
}
