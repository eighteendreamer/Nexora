package com.nexora.system.domain.model;

import com.nexora.core.config.ConfigOrigin;

/**
 * 功能开关的判定结果。
 *
 * <p><strong>把「配置值」与「最终是否生效」分开表达</strong>：平台硬关时租户配置可能
 * 是 {@code true}，但 {@code effective} 为 {@code false}。管理界面据此才能明确告诉
 * 管理员「你开了，但平台关了，所以不生效」——否则他会反复改配置并怀疑系统有 bug。
 *
 * <p>{@code description} 一并带出，是为了让管理界面能渲染「说明」列：
 * 说明是开关的元数据，随判定结果一起返回，调用方就不必为了拿一句说明再查一次仓储
 * （查了也拿不到——判定用的是平台级与租户级两条记录，取哪一条的说明是判定语义的一部分）。
 * 取值规则与 {@code enabled} 一致：<strong>租户级优先，未配置时回落平台级</strong>。
 *
 * @param code            开关编码
 * @param tenantEnabled   租户级配置值（未配置时为 {@code null}）
 * @param platformEnabled 平台级配置值
 * @param effective       最终是否生效
 * @param origin          生效值的来源
 * @param description     说明（租户级优先，回落平台级；两处都没有时为 {@code null}）
 */
public record FlagResolution(
        FlagCode code,
        Boolean tenantEnabled,
        boolean platformEnabled,
        boolean effective,
        ConfigOrigin origin,
        String description) {
}
