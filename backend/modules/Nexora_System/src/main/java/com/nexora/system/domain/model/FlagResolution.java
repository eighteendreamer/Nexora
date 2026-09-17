package com.nexora.system.domain.model;

/**
 * 功能开关的判定结果。
 *
 * <p><strong>把「配置值」与「最终是否生效」分开表达</strong>：平台硬关时租户配置可能
 * 是 {@code true}，但 {@code effective} 为 {@code false}。管理界面据此才能明确告诉
 * 管理员「你开了，但平台关了，所以不生效」——否则他会反复改配置并怀疑系统有 bug。
 *
 * @param code            开关编码
 * @param tenantEnabled   租户级配置值（未配置时为 {@code null}）
 * @param platformEnabled 平台级配置值
 * @param effective       最终是否生效
 * @param origin          生效值的来源
 */
public record FlagResolution(
        FlagCode code,
        Boolean tenantEnabled,
        boolean platformEnabled,
        boolean effective,
        ConfigOrigin origin) {
}
