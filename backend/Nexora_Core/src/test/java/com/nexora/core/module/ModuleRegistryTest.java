package com.nexora.core.module;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import org.junit.jupiter.api.Test;

/**
 * 模块注册中心测试，对应实施文档 §4.3 与 §10 Module Registry。
 */
class ModuleRegistryTest {

    private static ModuleRegistry 构建注册中心() {
        ModuleProperties properties = new ModuleProperties();

        ModuleProperties.ModuleSetting tenant = new ModuleProperties.ModuleSetting();
        tenant.setDisplayName("租户");
        tenant.setOrder(10);
        properties.getModules().put("tenant", tenant);

        ModuleProperties.ModuleSetting plugin = new ModuleProperties.ModuleSetting();
        plugin.setArtifact("Nexora_Plugin_API");
        plugin.setDisplayName("插件");
        plugin.setOrder(240);
        plugin.setEnabled(false);
        properties.getModules().put("plugin", plugin);

        return new ModuleRegistry(properties);
    }

    @Test
    void 应按命名规则推导对外模块名() {
        NexoraModule module = 构建注册中心().find("tenant").orElseThrow();

        assertThat(module.artifact()).isEqualTo("Nexora_Tenant");
        assertThat(module.displayName()).isEqualTo("租户");
        assertThat(module.enabled()).isTrue();
    }

    @Test
    void 显式声明的对外模块名应优先生效() {
        NexoraModule module = 构建注册中心().find("plugin").orElseThrow();

        assertThat(module.artifact()).isEqualTo("Nexora_Plugin_API");
        assertThat(module.enabled()).isFalse();
    }

    @Test
    void 模块列表应按展示顺序排列() {
        assertThat(构建注册中心().all())
                .extracting(NexoraModule::name)
                .containsExactly("tenant", "plugin");
    }

    @Test
    void 未注册模块应视为未启用() {
        assertThat(构建注册中心().isEnabled("server")).isFalse();
    }

    @Test
    void 断言未启用模块应抛出模块禁用异常() {
        ModuleRegistry registry = 构建注册中心();

        assertThatThrownBy(() -> registry.requireEnabled("plugin"))
                .isInstanceOf(NexoraException.class)
                .extracting(ex -> ((NexoraException) ex).getErrorCode())
                .isEqualTo(ErrorCode.MODULE_DISABLED);
    }
}
