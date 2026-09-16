package com.nexora.iam.application.query;

/**
 * 生效角色读模型（带分配上下文）。
 *
 * <p>角色编码来自角色聚合，作用域标识来自<strong>分配</strong>而非角色：
 * 同一个内置 {@code TENANT_OWNER} 被不同租户引用时，角色行的
 * {@code tenant_id} 都是 0（平台保留），只有分配的 {@code scope_id}
 * 才知道「在哪一个租户 / 企业生效」。
 *
 * @param code    角色编码
 * @param scope   作用域类型
 * @param scopeId 作用域标识
 */
public record EffectiveRoleView(String code, String scope, long scopeId) {
}
