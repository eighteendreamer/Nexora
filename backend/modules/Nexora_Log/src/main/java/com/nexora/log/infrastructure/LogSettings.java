package com.nexora.log.infrastructure;

import com.nexora.core.config.ResolvedConfig;
import com.nexora.system.api.SystemConfigFacade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 本模块的配置读取（带默认值）—— 照 M12 的 {@code MonitorSettings} 手法。
 *
 * <p>唯一的配置入口：保留期与跨度上限只从这里取，避免「有的调用点会回落默认、
 * 有的不会」——后者会让某个调用点在配置缺失时拿到 0。
 *
 * <p><strong>M04 不可用 → 默认值 + WARN</strong>（查询绝不因「配置读不到」而失败；
 * 与 M12 同一条判据）。<strong>不缓存</strong>：M04 已有缓存与失效链路，
 * 再缓存一层会让「配置改了不生效」，而保留期变更必须尽快生效。
 */
@Component("logSettings")
public class LogSettings {

    private static final Logger log = LoggerFactory.getLogger(LogSettings.class);

    private final ObjectProvider<SystemConfigFacade> configFacadeProvider;

    /**
     * 构造。
     *
     * @param configFacadeProvider M04 系统配置门面（可选依赖）
     */
    public LogSettings(ObjectProvider<SystemConfigFacade> configFacadeProvider) {
        this.configFacadeProvider = configFacadeProvider;
    }

    /**
     * 保留期（天；租户级，未配置回落默认）。
     *
     * @param tenantId 租户标识
     * @return 保留天数（[1, 3650]）
     */
    public int retentionDays(long tenantId) {
        return read(
                tenantId,
                LogConfigKeys.RETENTION_DAYS,
                LogConfigKeys.DEFAULT_RETENTION_DAYS,
                LogConfigKeys.MAX_RETENTION_DAYS,
                "保留期");
    }

    /**
     * 单次查询跨度上限（小时；租户级，未配置回落默认）。
     *
     * @param tenantId 租户标识
     * @return 小时数（[1, 8760]）
     */
    public int maxSpanHours(long tenantId) {
        return read(
                tenantId,
                LogConfigKeys.QUERY_MAX_SPAN_HOURS,
                LogConfigKeys.DEFAULT_QUERY_MAX_SPAN_HOURS,
                LogConfigKeys.MAX_QUERY_MAX_SPAN_HOURS,
                "查询跨度上限");
    }

    /**
     * 读取一个正整数配置（非法值夹回默认 + WARN）。
     *
     * @param tenantId 租户标识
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
        int value = facade.findInt(tenantId, key)
                .map(ResolvedConfig::value)
                .orElse(fallback);
        if (value < 1 || value > max) {
            log.warn("{}配置非法（{}，必须 1–{}），已回落默认值 {}（租户 {}，键 {}）",
                    label, value, max, fallback, tenantId, key);
            return fallback;
        }
        return value;
    }
}
