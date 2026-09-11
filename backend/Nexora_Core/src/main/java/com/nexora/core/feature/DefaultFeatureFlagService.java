package com.nexora.core.feature;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 基于配置的 Feature Flag 默认实现。
 *
 * <p>解析顺序：租户覆盖 -> 全局配置 -> {@code default-enabled}。
 * 该实现无状态、可被 M04 System 的持久化实现整体替换。
 */
public class DefaultFeatureFlagService implements FeatureFlagService {

    private static final Logger log = LoggerFactory.getLogger(DefaultFeatureFlagService.class);

    private final FeatureFlagProperties properties;

    public DefaultFeatureFlagService(FeatureFlagProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean isEnabled(String flagKey) {
        return isEnabled(flagKey, TenantContext.get());
    }

    @Override
    public boolean isEnabled(String flagKey, String tenantId) {
        if (flagKey == null || flagKey.isBlank()) {
            return properties.isDefaultEnabled();
        }
        if (tenantId != null && !tenantId.isBlank()) {
            Map<String, Boolean> tenantFlags = properties.getTenants().get(tenantId);
            if (tenantFlags != null) {
                Boolean tenantValue = tenantFlags.get(flagKey);
                if (tenantValue != null) {
                    return tenantValue;
                }
            }
        }
        Boolean globalValue = properties.getGlobal().get(flagKey);
        return globalValue != null ? globalValue : properties.isDefaultEnabled();
    }

    @Override
    public void require(String flagKey) {
        if (!isEnabled(flagKey)) {
            log.warn("功能开关未启用 flag={} tenant={}", flagKey, TenantContext.get());
            throw new NexoraException(ErrorCode.FEATURE_DISABLED, "功能 " + flagKey + " 未启用");
        }
    }
}
