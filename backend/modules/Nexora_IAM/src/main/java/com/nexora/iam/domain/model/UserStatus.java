package com.nexora.iam.domain.model;

/**
 * 用户账号状态。
 *
 * <p>对应 {@code 02-domain-model.md} §2.2 状态机：
 * <pre>
 *              disable()                 enable()
 *   ACTIVE ─────────────────► DISABLED ─────────────► ACTIVE
 *      │  ▲
 *      │  │ unlock() / 锁定到期自动解除
 * lock()│  │
 *      ▼  │
 *    LOCKED
 * </pre>
 *
 * <p>{@link #LOCKED} 与 {@link #DISABLED} 的区别：前者是<strong>安全策略自动触发</strong>
 * （可自动解除），后者是<strong>管理动作</strong>（需人工恢复）。两者语义不同，不能合并。
 */
public enum UserStatus {

    /** 正常可用。 */
    ACTIVE,

    /** 已被管理员禁用，需人工恢复。 */
    DISABLED,

    /** 因连续登录失败被锁定，到期自动解除。 */
    LOCKED
}
