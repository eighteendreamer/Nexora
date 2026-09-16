package com.nexora.iam.domain.model;

/**
 * 角色状态。
 *
 * <p>对应 {@code 02-domain-model.md} §3.1。禁用角色不参与有效权限展开，
 * 但角色与权限点的绑定关系保留，重新启用即恢复。
 */
public enum RoleStatus {

    /** 正常可用。 */
    ACTIVE,

    /** 已禁用。 */
    DISABLED
}
