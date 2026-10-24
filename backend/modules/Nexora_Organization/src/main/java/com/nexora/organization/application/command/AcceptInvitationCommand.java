package com.nexora.organization.application.command;

/**
 * 接受企业邀请命令。
 *
 * <p>接受邀请时用户尚未归属任何企业，企业由令牌本身确定
 * （{@code 04-api-contract.md} §7.4）。
 *
 * <p>⚠️ <strong>刻意不含 {@code userId}（2026-10-24，O-57）</strong>：
 * 绑定到哪个账号<strong>必须</strong>取自会话（{@code CurrentOperatorResolver.userId()}），
 * 不能由请求体自报 —— 那等于让调用方决定「这条邀请把员工绑到谁的账号上」，
 * 持有令牌者即可把员工绑到任意用户（含他人）的账号
 * （AGENTS.md：默认不信任外部输入；身份只能来自会话）。
 *
 * <p>本端点需要登录（不在 {@code PUBLIC_ENDPOINTS}），会话身份是现成的。
 *
 * @param token 邀请令牌
 */
public record AcceptInvitationCommand(String token) {
}
