package com.nexora.testcase.infrastructure;

import com.nexora.core.config.ResolvedConfig;
import com.nexora.system.api.SystemConfigFacade;
import java.time.Duration;
import org.springframework.stereotype.Component;

/** 外部执行服务配置；缺少配置时保持关闭并明确失败。 */
@Component
public class TestExecutionSettings {
    public static final String ENABLED = "nexora.testcase.execution.enabled";
    public static final String BASE_URL = "nexora.testcase.execution.base-url";
    public static final String PROVIDER_CODE = "nexora.testcase.execution.provider-code";
    public static final String SIGNING_SECRET = "nexora.testcase.execution.signing-secret";
    public static final String TIMEOUT_SECONDS = "nexora.testcase.execution.timeout-seconds";

    private final SystemConfigFacade facade;

    public TestExecutionSettings(SystemConfigFacade facade) {
        this.facade = facade;
    }

    public boolean enabled(long tenantId) {
        return facade.findBoolean(tenantId, ENABLED).map(ResolvedConfig::value).orElse(false);
    }

    public String required(long tenantId, String key) {
        return facade.findString(tenantId, key).map(ResolvedConfig::value)
                .filter(value -> !value.isBlank())
                .orElseThrow(() -> new IllegalStateException("外部执行服务配置缺失：" + key));
    }

    public String webhookSecret(long tenantId, String providerCode) {
        if (providerCode == null || providerCode.isBlank()) {
            throw new IllegalArgumentException("providerCode 不能为空");
        }
        String providerKey = "nexora.testcase.execution." + providerCode.trim() + ".signing-secret";
        return required(tenantId, providerKey);
    }

    public Duration timeout(long tenantId) {
        int seconds = facade.findInt(tenantId, TIMEOUT_SECONDS).map(ResolvedConfig::value).orElse(30);
        if (seconds < 1 || seconds > 300) {
            throw new IllegalStateException("外部执行服务超时配置不合法");
        }
        return Duration.ofSeconds(seconds);
    }
}
