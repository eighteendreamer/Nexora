package com.nexora.system.adapter.input.web.dto;

import com.nexora.system.domain.model.FlagResolution;

/**
 * 功能开关响应（<strong>含最终判定结果</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §5。{@code effective} 是本接口的重点：
 * 平台硬关时即使租户配置为 {@code true}，{@code effective} 也是 {@code false}。
 * 把「配置值」与「最终是否生效」分开返回，管理界面才能明确告诉管理员
 * 「你开了，但平台关了，所以不生效」——否则他会反复改配置并怀疑系统有 bug（决策 D25）。
 *
 * <p>{@code description} 是开关的说明，与 {@code enabled} 同源（租户级优先、
 * 回落平台级）。它随判定结果一起返回：管理界面的「说明」列需要它，
 * 而调用方没有别的途径拿到——判定用到的两条记录只在这里被同时持有。
 *
 * @param code            开关编码
 * @param enabled         租户级配置值；{@code null} 表示该租户未配置，此时看
 *                        {@code platformEnabled} 与 {@code origin}
 * @param origin          生效值的来源：TENANT / PLATFORM_DEFAULT
 * @param platformEnabled 平台级配置值
 * @param effective       最终是否生效
 * @param description     说明（租户级优先，回落平台级），两处都没有时为 {@code null}
 */
public record FeatureFlagResponse(
        String code,
        Boolean enabled,
        String origin,
        boolean platformEnabled,
        boolean effective,
        String description) {

    /**
     * 由判定结果转换。
     *
     * @param resolution 开关判定结果
     * @return 功能开关响应
     */
    public static FeatureFlagResponse from(FlagResolution resolution) {
        return new FeatureFlagResponse(
                resolution.code().value(),
                resolution.tenantEnabled(),
                resolution.origin().name(),
                resolution.platformEnabled(),
                resolution.effective(),
                resolution.description());
    }
}
