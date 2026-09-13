package com.nexora.organization.adapter.input.web.dto;

import com.nexora.organization.domain.model.OrganizationInvitation;
import java.time.Instant;

/**
 * 邀请响应（列表 / 撤销）。
 *
 * <p><strong>刻意不含令牌</strong>（设计决策 D27）：令牌只创建时返回一次，
 * 可重复查看的令牌等价于长期凭据，一旦日志或界面泄露就无法追责。
 *
 * @param id          邀请标识
 * @param employeeId  关联员工标识，可为空
 * @param email       被邀请人邮箱
 * @param status      邀请状态
 * @param expiresAt   过期时间
 * @param acceptedAt  接受时间，可为空
 * @param invitedBy   邀请人
 * @param createdAt   创建时间
 */
public record InvitationResponse(
        Long id,
        Long employeeId,
        String email,
        String status,
        Instant expiresAt,
        Instant acceptedAt,
        String invitedBy,
        Instant createdAt) {

    /**
     * 由领域对象转换。
     *
     * @param invitation 邀请聚合
     * @return 响应 DTO
     */
    public static InvitationResponse from(OrganizationInvitation invitation) {
        return new InvitationResponse(
                invitation.getId(),
                invitation.getEmployeeId(),
                invitation.getEmail().value(),
                invitation.getStatus().name(),
                invitation.getExpiresAt(),
                invitation.getAcceptedAt(),
                invitation.getInvitedBy(),
                invitation.getCreatedAt());
    }
}
