package com.nexora.organization.application.command;

/**
 * 接受企业邀请命令。
 *
 * <p>接受邀请时用户尚未归属任何企业，企业由令牌本身确定
 * （{@code 04-api-contract.md} §7.4）。
 *
 * @param token  邀请令牌
 * @param userId 接受邀请的账号标识，由 M03 IAM 提供
 */
public record AcceptInvitationCommand(String token, String userId) {
}
