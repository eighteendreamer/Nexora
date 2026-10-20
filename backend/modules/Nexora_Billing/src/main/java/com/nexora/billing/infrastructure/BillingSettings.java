package com.nexora.billing.infrastructure;

import com.nexora.core.config.ResolvedConfig;
import com.nexora.system.api.SystemConfigFacade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 本模块的配置读取（带默认值）—— 照 M12–M18 的手法。
 *
 * <p><b>M04 不可用 → 默认值 + WARN</b>；<b>不缓存</b>；非法值<b>夹回默认 + WARN</b>。
 */
@Component("billingSettings")
public class BillingSettings {

    private static final Logger log = LoggerFactory.getLogger(BillingSettings.class);

    private final ObjectProvider<SystemConfigFacade> configFacadeProvider;

    /**
     * 构造。
     *
     * @param configFacadeProvider M04 门面（可选依赖）
     */
    public BillingSettings(ObjectProvider<SystemConfigFacade> configFacadeProvider) {
        this.configFacadeProvider = configFacadeProvider;
    }

    /**
     * 试用天数上限。
     *
     * @param tenantId 租户
     * @return 上限（`[1, 90]`）
     */
    public int maxTrialDays(long tenantId) {
        return readInt(
                tenantId, BillingConfigKeys.TRIAL_DAYS_MAX,
                BillingConfigKeys.DEFAULT_TRIAL_DAYS_MAX, BillingConfigKeys.HARD_TRIAL_DAYS_MAX,
                "计费试用天数上限");
    }

    /**
     * 逾期宽限期上限（天）。
     *
     * @param tenantId 租户
     * @return 上限（`[1, 60]`）
     */
    public int maxGraceDays(long tenantId) {
        return readInt(
                tenantId, BillingConfigKeys.GRACE_DAYS_MAX,
                BillingConfigKeys.DEFAULT_GRACE_DAYS_MAX, BillingConfigKeys.HARD_GRACE_DAYS_MAX,
                "计费宽限期上限");
    }

    /**
     * 分页上限。
     *
     * @param tenantId 租户
     * @return 上限（`[1, 500]`）
     */
    public int pageMaxSize(long tenantId) {
        return readInt(
                tenantId, BillingConfigKeys.PAGE_MAX_SIZE,
                BillingConfigKeys.DEFAULT_PAGE_MAX_SIZE, BillingConfigKeys.HARD_PAGE_MAX_SIZE,
                "计费分页上限");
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
