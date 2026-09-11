package com.nexora.core.feature;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Feature Flag 配置。
 *
 * <p>示例：
 * <pre>
 * nexora:
 *   features:
 *     default-enabled: false
 *     global:
 *       server-terminal: true
 *     tenants:
 *       t-1001:
 *         ai-ops: true
 * </pre>
 *
 * <p>后续由 M04 System / M01 Tenant 提供持久化与运行时变更能力，
 * 本配置类只作为默认实现的数据来源。
 */
@ConfigurationProperties(prefix = "nexora.features")
public class FeatureFlagProperties {

    /** 未显式配置时的兜底值，默认关闭，避免功能被意外放开。 */
    private boolean defaultEnabled = false;

    /** 全局开关。 */
    private Map<String, Boolean> global = new LinkedHashMap<>();

    /** 租户维度覆盖：tenantId -> (flagKey -> enabled)。 */
    private Map<String, Map<String, Boolean>> tenants = new LinkedHashMap<>();

    public boolean isDefaultEnabled() {
        return defaultEnabled;
    }

    public void setDefaultEnabled(boolean defaultEnabled) {
        this.defaultEnabled = defaultEnabled;
    }

    public Map<String, Boolean> getGlobal() {
        return global;
    }

    public void setGlobal(Map<String, Boolean> global) {
        this.global = global;
    }

    public Map<String, Map<String, Boolean>> getTenants() {
        return tenants;
    }

    public void setTenants(Map<String, Map<String, Boolean>> tenants) {
        this.tenants = tenants;
    }
}
