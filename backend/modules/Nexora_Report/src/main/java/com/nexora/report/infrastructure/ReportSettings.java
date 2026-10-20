package com.nexora.report.infrastructure;

import com.nexora.core.config.ResolvedConfig;
import com.nexora.system.api.SystemConfigFacade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 本模块的配置读取（带默认值）—— 照 M12–M17 的手法。
 *
 * <p><b>M04 不可用 → 默认值 + WARN</b>；<b>不缓存</b>（M04 已有缓存与失效链路）；
 * 非法值（越界）<b>夹回默认 + WARN</b>。
 */
@Component("reportSettings")
public class ReportSettings {

    private static final Logger log = LoggerFactory.getLogger(ReportSettings.class);

    private final ObjectProvider<SystemConfigFacade> configFacadeProvider;

    /**
     * 构造。
     *
     * @param configFacadeProvider M04 系统配置门面（可选依赖）
     */
    public ReportSettings(ObjectProvider<SystemConfigFacade> configFacadeProvider) {
        this.configFacadeProvider = configFacadeProvider;
    }

    /**
     * 一次取数的行数上限。
     *
     * @param tenantId 租户
     * @return 上限
     */
    public int maxRows(long tenantId) {
        return readInt(
                tenantId, ReportConfigKeys.ROWS_MAX, ReportConfigKeys.DEFAULT_ROWS_MAX,
                ReportConfigKeys.HARD_ROWS_MAX, "报表行数上限");
    }

    /**
     * 聚合分组数上限。
     *
     * @param tenantId 租户
     * @return 上限
     */
    public int maxGroups(long tenantId) {
        return readInt(
                tenantId, ReportConfigKeys.GROUPS_MAX, ReportConfigKeys.DEFAULT_GROUPS_MAX,
                ReportConfigKeys.HARD_GROUPS_MAX, "报表分组上限");
    }

    /**
     * 分页上限。
     *
     * @param tenantId 租户
     * @return 上限
     */
    public int pageMaxSize(long tenantId) {
        return readInt(
                tenantId, ReportConfigKeys.PAGE_MAX_SIZE, ReportConfigKeys.DEFAULT_PAGE_MAX_SIZE,
                ReportConfigKeys.HARD_PAGE_MAX_SIZE, "报表分页上限");
    }

    private int readInt(long tenantId, String key, int fallback, int max, String label) {
        SystemConfigFacade facade = configFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("系统配置模块不可用，{}回落默认值 {}（租户 {}）", label, fallback, tenantId);
            return fallback;
        }
        int value = facade.findInt(tenantId, key).map(ResolvedConfig::value).orElse(fallback);
        if (value < 1) {
            log.warn(
                    "{}配置非法（{}，必须 ≥1），已回落默认值 {}（租户 {}，键 {}）",
                    label, value, fallback, tenantId, key);
            return fallback;
        }
        return Math.min(value, max);
    }
}
