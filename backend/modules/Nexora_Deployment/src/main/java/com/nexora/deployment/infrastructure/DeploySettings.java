package com.nexora.deployment.infrastructure;

import com.nexora.core.config.ResolvedConfig;
import com.nexora.deployment.domain.model.TargetLimits;
import com.nexora.system.api.SystemConfigFacade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 本模块的配置读取（带默认值）—— 照 M12/M13/M14/M17 的手法。
 *
 * <p><strong>M04 不可用 → 默认值 + WARN</strong>（保存目标绝不因「配置读不到」而失败）；
 * <strong>不缓存</strong>（M04 已有缓存与失效链路 —— 再缓存一层会让「配置改了不生效」）。
 * 非法值（越界）<strong>夹回默认 + WARN</strong>（配置错不能变成保存错）。
 */
@Component("deploySettings")
public class DeploySettings {

    private static final Logger log = LoggerFactory.getLogger(DeploySettings.class);

    private final ObjectProvider<SystemConfigFacade> configFacadeProvider;

    /**
     * 构造。
     *
     * @param configFacadeProvider M04 系统配置门面（可选依赖）
     */
    public DeploySettings(ObjectProvider<SystemConfigFacade> configFacadeProvider) {
        this.configFacadeProvider = configFacadeProvider;
    }

    /**
     * 每阶段输出截断上限（KB）。
     *
     * @param tenantId 租户
     * @return KB（[1, {@value DeployConfigKeys#HARD_MAX_OUTPUT_KB}]）
     */
    public int maxOutputKb(long tenantId) {
        return read(
                tenantId,
                DeployConfigKeys.MAX_OUTPUT_KB,
                DeployConfigKeys.DEFAULT_MAX_OUTPUT_KB,
                DeployConfigKeys.HARD_MAX_OUTPUT_KB,
                "部署输出上限");
    }

    /**
     * 保存目标时的上限集合（把 4 个键一次读齐）。
     *
     * @param tenantId 租户
     * @return 上限集合（已夹到硬上限以内）
     */
    public TargetLimits targetLimits(long tenantId) {
        int commandMaxLength = read(
                tenantId,
                DeployConfigKeys.COMMAND_MAX_LENGTH,
                DeployConfigKeys.DEFAULT_COMMAND_MAX_LENGTH,
                TargetLimits.HARD_MAX_COMMAND_LENGTH,
                "命令长度上限");
        int maxRetries = read(
                tenantId,
                DeployConfigKeys.HEALTH_MAX_RETRIES,
                TargetLimits.HARD_MAX_RETRIES,
                TargetLimits.HARD_MAX_RETRIES,
                "健康检查重试上限");
        int maxInterval = read(
                tenantId,
                DeployConfigKeys.HEALTH_MAX_INTERVAL_SECONDS,
                TargetLimits.HARD_MAX_INTERVAL_SECONDS,
                TargetLimits.HARD_MAX_INTERVAL_SECONDS,
                "健康检查间隔上限");
        // ⚠️ 总时长上限不是键（常量）—— 见 DeployConfigKeys 的类注释
        return new TargetLimits(
                commandMaxLength, maxRetries, maxInterval, TargetLimits.HARD_MAX_TOTAL_SECONDS);
    }

    /**
     * 读取一个正整数配置（非法值夹回默认 + WARN）。
     *
     * @param tenantId 租户
     * @param key      配置键
     * @param fallback 默认值
     * @param max      上界（含）
     * @param label    人类可读名（WARN 里用）
     * @return 安全值
     */
    private int read(long tenantId, String key, int fallback, int max, String label) {
        SystemConfigFacade facade = configFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("系统配置模块不可用，{}回落默认值 {}（租户 {}）", label, fallback, tenantId);
            return fallback;
        }
        int value = facade.findInt(tenantId, key).map(ResolvedConfig::value).orElse(fallback);
        if (value < 1 || value > max) {
            log.warn(
                    "{}配置非法（{}，必须 1–{}），已回落默认值 {}（租户 {}，键 {}）",
                    label, value, max, fallback, tenantId, key);
            return fallback;
        }
        return value;
    }
}
