package com.nexora.cicd.infrastructure;

import com.nexora.core.config.ResolvedConfig;
import com.nexora.system.api.SystemConfigFacade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 本模块的配置读取（带默认值）—— 照 M12/M13/M17 的手法。
 *
 * <p><strong>M04 不可用 → 默认值 + WARN</strong>（触发与执行绝不因「配置读不到」而失败）；
 * <strong>不缓存</strong>（M04 已有缓存与失效链路——再缓存一层会让「配置改了不生效」）。
 * 非法值（越界）**夹回默认 + WARN**（配置错不能变成执行错）。
 */
@Component("ciSettings")
public class CiSettings {

    private static final Logger log = LoggerFactory.getLogger(CiSettings.class);

    private final ObjectProvider<SystemConfigFacade> configFacadeProvider;

    /**
     * 构造。
     *
     * @param configFacadeProvider M04 系统配置门面（可选依赖）
     */
    public CiSettings(ObjectProvider<SystemConfigFacade> configFacadeProvider) {
        this.configFacadeProvider = configFacadeProvider;
    }

    /**
     * 运行 / 日志 / 旧修订的保留天数。
     *
     * @param tenantId 租户
     * @return 天数（[1, {@value CiConfigKeys#MAX_RUN_RETENTION_DAYS}]）
     */
    public int runRetentionDays(long tenantId) {
        return read(
                tenantId,
                CiConfigKeys.RUN_RETENTION_DAYS,
                CiConfigKeys.DEFAULT_RUN_RETENTION_DAYS,
                CiConfigKeys.MAX_RUN_RETENTION_DAYS,
                "运行保留期");
    }

    /**
     * 单步缺省超时（秒）。
     *
     * @param tenantId 租户
     * @return 秒数（[1, {@value CiConfigKeys#MAX_STEP_TIMEOUT_SECONDS}]——上界是 M10 硬约束）
     */
    public int stepTimeoutSeconds(long tenantId) {
        return read(
                tenantId,
                CiConfigKeys.STEP_TIMEOUT_SECONDS,
                CiConfigKeys.DEFAULT_STEP_TIMEOUT_SECONDS,
                CiConfigKeys.MAX_STEP_TIMEOUT_SECONDS,
                "单步超时");
    }

    /**
     * 租户级并发 run 上限（D107 的同族闸门）。
     *
     * @param tenantId 租户
     * @return 上限（[1, {@value CiConfigKeys#MAX_RUN_MAX_CONCURRENT}]）
     */
    public int maxConcurrentRuns(long tenantId) {
        return read(
                tenantId,
                CiConfigKeys.RUN_MAX_CONCURRENT,
                CiConfigKeys.DEFAULT_RUN_MAX_CONCURRENT,
                CiConfigKeys.MAX_RUN_MAX_CONCURRENT,
                "并发运行上限");
    }

    /**
     * 单个日志段上限（KB）。
     *
     * @param tenantId 租户
     * @return KB（[1, {@value CiConfigKeys#MAX_LOG_SEGMENT_MAX_KB}]）
     */
    public int logSegmentMaxKb(long tenantId) {
        return read(
                tenantId,
                CiConfigKeys.LOG_SEGMENT_MAX_KB,
                CiConfigKeys.DEFAULT_LOG_SEGMENT_MAX_KB,
                CiConfigKeys.MAX_LOG_SEGMENT_MAX_KB,
                "日志段上限");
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
