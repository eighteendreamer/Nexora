package com.nexora.tenant.domain.model;

/**
 * 租户成员状态。
 *
 * <p>移除成员为软删除：保留归属历史，重新加入时复用同一行记录。
 */
public enum MemberStatus {

    /** 生效中。 */
    ACTIVE,

    /** 已移除。 */
    REMOVED
}
