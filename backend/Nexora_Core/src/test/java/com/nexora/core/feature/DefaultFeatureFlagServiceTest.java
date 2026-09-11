package com.nexora.core.feature;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Feature Flag 测试。
 *
 * <p>对应实施文档 §10 Feature Flag、§11 租户级 Feature Flag，
 * 以及 AGENTS.md「影响租户业务行为的配置必须支持按租户维度生效」。
 */
class DefaultFeatureFlagServiceTest {

    private static DefaultFeatureFlagService 构建服务() {
        FeatureFlagProperties properties = new FeatureFlagProperties();
        properties.setDefaultEnabled(false);
        properties.setGlobal(Map.of("server-terminal", true, "ai-sql", false));
        properties.setTenants(Map.of("t-1001", Map.of("ai-sql", true)));
        return new DefaultFeatureFlagService(properties);
    }

    @AfterEach
    void 清理租户上下文() {
        TenantContext.clear();
    }

    @Test
    void 应读取全局开关() {
        assertThat(构建服务().isEnabled("server-terminal")).isTrue();
    }

    @Test
    void 租户覆盖应优先于全局配置() {
        assertThat(构建服务().isEnabled("ai-sql", "t-1001")).isTrue();
        assertThat(构建服务().isEnabled("ai-sql", "t-2002")).isFalse();
    }

    @Test
    void 应从租户上下文自动解析租户标识() {
        TenantContext.set("t-1001");

        assertThat(构建服务().isEnabled("ai-sql")).isTrue();
    }

    @Test
    void 未配置的开关应回退到默认关闭() {
        assertThat(构建服务().isEnabled("not-configured")).isFalse();
    }

    @Test
    void 断言未启用开关应抛出功能未启用异常() {
        assertThatThrownBy(() -> 构建服务().require("ai-sql"))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FEATURE_DISABLED);
    }
}
