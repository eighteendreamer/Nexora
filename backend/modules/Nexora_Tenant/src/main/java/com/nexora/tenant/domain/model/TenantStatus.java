package com.nexora.tenant.domain.model;

/**
 * 租户状态。
 *
 * <p>对应 {@code 02-domain-model.md} §2.3 状态机：
 * <pre>
 *   ACTIVE &lt;--&gt; DISABLED --&gt; ARCHIVED（终态）
 *   ACTIVE --&gt; ARCHIVED
 * </pre>
 *
 * <p>注意：租户到期（{@code expiredAt}）与状态是<strong>正交维度</strong>，
 * 过期不会改变状态，也不会自动流转为 {@link #DISABLED}。
 */
public enum TenantStatus {

    /** 正常可用。 */
    ACTIVE,

    /** 已禁用，不可访问。 */
    DISABLED,

    /** 已归档，终态，不可再变更。 */
    ARCHIVED
}
