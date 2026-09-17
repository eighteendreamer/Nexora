package com.nexora.system.api;

import java.util.Map;

/**
 * 功能开关读取门面。
 *
 * <p>判定一律走领域的 {@code ConfigResolver#resolveFlag}，调用方<strong>不得</strong>
 * 自行按「租户优先」合并配置：平台级关闭是<strong>硬关</strong>，租户配置无法覆盖。
 * 若各模块自己合并，平台就失去了紧急关停能力——而这个能力只在事故时用得上，
 * 平时不会发现它坏了（决策 D12）。
 *
 * <p>开关编码不存在时返回 {@code false}，不抛异常：平台没有定义就等于平台没开，
 * 按硬关处理。否则任何模块拼错一个编码就会让业务请求 500，而正确答案本是「关闭」。
 */
public interface FeatureFlagFacade {

    /**
     * 判定开关对某租户是否最终生效。
     *
     * @param tenantId 租户标识，{@code 0} 表示平台自身
     * @param code     开关编码
     * @return 是否生效（平台硬关时恒为 {@code false}）
     */
    boolean isEnabled(long tenantId, String code);

    /**
     * 查某租户全部开关的最终判定结果。
     *
     * <p>返回的是<strong>生效结果</strong>而非配置值：平台硬关时租户配置为
     * {@code true} 也不生效。需要区分「配置值」与「是否生效」时走 HTTP 接口
     * （{@code GET /api/v1/system/feature-flags} 返回 {@code effective}）。
     *
     * @param tenantId 租户标识
     * @return 开关编码 → 是否生效
     */
    Map<String, Boolean> effectiveFlags(long tenantId);
}
