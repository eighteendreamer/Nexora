package com.nexora.organization.domain.model;

/**
 * 邀请状态。
 *
 * <p>对应 {@code 02-domain-model.md} §9。邀请有有效期且需防重放，
 * 因此状态必须持久化（{@code 03-database-design.md} §3.8）。
 */
public enum InvitationStatus {

    /** 待接受。 */
    PENDING,

    /** 已被接受。 */
    ACCEPTED,

    /** 已过期。 */
    EXPIRED,

    /** 已被撤销。 */
    REVOKED
}
