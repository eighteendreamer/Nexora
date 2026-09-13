package com.nexora.organization.domain.model;

/**
 * 企业状态。
 *
 * <p>对应 {@code 02-domain-model.md} §2.3 状态机：{@code ACTIVE <-> DISABLED}。
 * 只有两个状态且可双向流转，<strong>不设终态</strong>——企业停用是运营动作，
 * 客户可能恢复使用，不应设计成不可逆。
 */
public enum OrganizationStatus {

    /** 正常可用。 */
    ACTIVE,

    /** 已停用，不可新增下级，但已有数据仍可查询。 */
    DISABLED
}
