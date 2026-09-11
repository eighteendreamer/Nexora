package com.nexora.tenant.adapter.input.web.dto;

import com.nexora.tenant.domain.model.TenantMember;
import java.time.Instant;

/**
 * 租户成员响应。
 *
 * @param userId     用户标识
 * @param memberType 成员类型
 * @param status     成员状态
 * @param joinedAt   加入时间
 */
public record MemberResponse(String userId, String memberType, String status, Instant joinedAt) {

    /**
     * 由领域对象转换。
     *
     * @param member 成员聚合
     * @return 响应 DTO
     */
    public static MemberResponse from(TenantMember member) {
        return new MemberResponse(
                member.getUserId(),
                member.getMemberType().name(),
                member.getStatus().name(),
                member.getJoinedAt());
    }
}
