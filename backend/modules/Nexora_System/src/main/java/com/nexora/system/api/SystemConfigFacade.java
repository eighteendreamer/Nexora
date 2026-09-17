package com.nexora.system.api;

import com.nexora.core.config.ResolvedConfig;
import java.util.Optional;

/**
 * 系统参数读取门面。
 *
 * <p>其它模块<strong>只能</strong>通过本门面读取系统参数，不得直接查
 * {@code core.sys_config}：「平台默认 + 租户覆盖」的回落逻辑只允许有一处实现
 * （{@code 02-domain-model.md} §4）。若允许各模块直接查表，回落语义迟早各写一套，
 * 而这类 bug 只在特定租户下复现，极难排查。
 *
 * <p><strong>一律返回带来源的 {@link ResolvedConfig}</strong>，不返回裸值：
 * 调用方需要知道自己拿到的是租户配置还是平台默认。例如缓存失效、诊断
 * 「为什么这个租户的值和平台不一样」都依赖来源标记。
 *
 * <p>查不到时返回 {@link Optional#empty()}，而不是抛异常：配置本就可以不配置，
 * 由调用方用 {@link #getIntOrDefault} 或自己的默认值兜底。键名格式非法同样按
 * 「未配置」处理——格式非法的键不可能存在于库中。
 */
public interface SystemConfigFacade {

    /**
     * 读取字符串配置。
     *
     * @param tenantId 租户标识，{@code 0} 表示平台默认
     * @param key      配置键
     * @return 带来源的取值，两处都未配置时为空
     */
    Optional<ResolvedConfig<String>> findString(long tenantId, String key);

    /**
     * 读取整数配置。
     *
     * <p>值无法按整数解析时返回空（与领域侧 {@code ConfigResolver.resolveInt}
     * 回落默认值同一语义）：调用方用 {@link #getIntOrDefault} 取默认值。
     *
     * @param tenantId 租户标识，{@code 0} 表示平台默认
     * @param key      配置键
     * @return 带来源的取值，未配置或值不是整数时为空
     */
    Optional<ResolvedConfig<Integer>> findInt(long tenantId, String key);

    /**
     * 读取布尔配置。
     *
     * @param tenantId 租户标识，{@code 0} 表示平台默认
     * @param key      配置键
     * @return 带来源的取值，未配置时为空
     */
    Optional<ResolvedConfig<Boolean>> findBoolean(long tenantId, String key);

    /**
     * 读取整数配置，未配置时返回给定默认值。
     *
     * <p>本方法<strong>不返回来源</strong>：调用方已经明确表示「拿不到就用默认值」，
     * 它关心的是能不能跑起来，不是值从哪来。需要来源时用 {@link #findInt}。
     *
     * @param tenantId     租户标识，{@code 0} 表示平台默认
     * @param key          配置键
     * @param defaultValue 未配置或值不是整数时的默认值
     * @return 取值
     */
    int getIntOrDefault(long tenantId, String key, int defaultValue);
}
