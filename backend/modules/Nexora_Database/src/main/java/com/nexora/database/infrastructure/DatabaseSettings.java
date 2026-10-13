package com.nexora.database.infrastructure;

import com.nexora.core.config.ResolvedConfig;
import com.nexora.system.api.SystemConfigFacade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 本模块的配置读取（带默认值）—— 照 M12 {@code MonitorSettings} / M13 {@code LogSettings} 手法。
 *
 * <p>唯一的配置入口：四个键只从这里取，避免「有的调用点会回落默认、有的不会」——
 * 后者会让某个调用点在配置缺失时拿到 0（0 行上限 / 0 秒超时都是灾难性取值）。
 *
 * <p><strong>M04 不可用 → 默认值 + WARN</strong>（查询绝不因「配置读不到」而失败；
 * 与 M12/M13 同一条判据）。<strong>不缓存</strong>：M04 已有缓存与失效链路，
 * 再缓存一层会让「配置改了不生效」。
 */
@Component("databaseSettings")
public class DatabaseSettings {

    private static final Logger log = LoggerFactory.getLogger(DatabaseSettings.class);

    private final ObjectProvider<SystemConfigFacade> configFacadeProvider;

    /**
     * 构造。
     *
     * @param configFacadeProvider M04 系统配置门面（可选依赖）
     */
    public DatabaseSettings(ObjectProvider<SystemConfigFacade> configFacadeProvider) {
        this.configFacadeProvider = configFacadeProvider;
    }

    /**
     * 行数帽（租户级，未配置回落默认）。
     *
     * @param tenantId 租户
     * @return 行数（[1, {@value DatabaseConfigKeys#MAX_QUERY_MAX_ROWS}]）
     */
    public int maxRows(long tenantId) {
        return read(
                tenantId,
                DatabaseConfigKeys.QUERY_MAX_ROWS,
                DatabaseConfigKeys.DEFAULT_QUERY_MAX_ROWS,
                DatabaseConfigKeys.MAX_QUERY_MAX_ROWS,
                "行数帽");
    }

    /**
     * 超时秒数（租户级，未配置回落默认）。
     *
     * @param tenantId 租户
     * @return 秒数（[1, {@value DatabaseConfigKeys#MAX_QUERY_TIMEOUT_SECONDS}]）
     */
    public int timeoutSeconds(long tenantId) {
        return read(
                tenantId,
                DatabaseConfigKeys.QUERY_TIMEOUT_SECONDS,
                DatabaseConfigKeys.DEFAULT_QUERY_TIMEOUT_SECONDS,
                DatabaseConfigKeys.MAX_QUERY_TIMEOUT_SECONDS,
                "查询超时");
    }

    /**
     * 结果字节帽 MB（租户级，未配置回落默认）。
     *
     * @param tenantId 租户
     * @return MB（[1, {@value DatabaseConfigKeys#MAX_QUERY_MAX_RESULT_MB}]）
     */
    public int maxResultMb(long tenantId) {
        return read(
                tenantId,
                DatabaseConfigKeys.QUERY_MAX_RESULT_MB,
                DatabaseConfigKeys.DEFAULT_QUERY_MAX_RESULT_MB,
                DatabaseConfigKeys.MAX_QUERY_MAX_RESULT_MB,
                "结果字节帽");
    }

    /**
     * 历史保留天数（租户级，未配置回落默认）。
     *
     * @param tenantId 租户
     * @return 天数（[1, {@value DatabaseConfigKeys#MAX_HISTORY_RETENTION_DAYS}]）
     */
    public int historyRetentionDays(long tenantId) {
        return read(
                tenantId,
                DatabaseConfigKeys.HISTORY_RETENTION_DAYS,
                DatabaseConfigKeys.DEFAULT_HISTORY_RETENTION_DAYS,
                DatabaseConfigKeys.MAX_HISTORY_RETENTION_DAYS,
                "历史保留期");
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
