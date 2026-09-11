package com.nexora.tenant.domain.model;

/**
 * 租户成员类型。
 *
 * <p>对应 {@code 02-domain-model.md} §3.2。成员类型决定该用户在租户内的基础权限，
 * 更细粒度的权限判定由 Nexora_IAM（M03）负责。
 */
public enum MemberType {

    /** 租户所有者。创建租户时自动产生，租户必须始终保留至少一个。 */
    OWNER,

    /** 租户管理员。 */
    ADMIN,

    /** 普通成员。 */
    MEMBER
}
