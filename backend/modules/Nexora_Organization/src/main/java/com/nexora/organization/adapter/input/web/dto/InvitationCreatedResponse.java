package com.nexora.organization.adapter.input.web.dto;

import com.nexora.organization.domain.model.OrganizationInvitation;
import java.time.Instant;

/**
 * 创建邀请的响应。
 *
 * <p>与 {@link InvitationResponse} 的唯一差别是<strong>携带令牌</strong>：
 * 令牌只在创建时返回一次，不提供查询接口（设计决策 D27）。
 * 单独定义一个 DTO 而不是给列表响应加个可为空的 {@code token} 字段，
 * 是为了让「哪些响应会带令牌」在类型上就是显式的——
 * 一个可为空的字段迟早会被某次改动顺手填上值。
 *
 * @param id        邀请标识
 * @param email     被邀请人邮箱
 * @param token     邀请令牌，仅此一次返回
 * @param status    邀请状态
 * @param expiresAt 过期时间
 * @param createdAt 创建时间
 */
public record InvitationCreatedResponse(
        Long id,
        String email,
        String token,
        String status,
        Instant expiresAt,
        Instant createdAt) {

    /**
     * 由领域对象转换。
     *
     * @param invitation 邀请聚合
     * @return 响应 DTO
     */
    public static InvitationCreatedResponse from(OrganizationInvitation invitation) {
        return new InvitationCreatedResponse(
                invitation.getId(),
                invitation.getEmail().value(),
                invitation.getToken(),
                invitation.getStatus().name(),
                invitation.getExpiresAt(),
                invitation.getCreatedAt());
    }
}
