package com.nexora.system;

import com.nexora.system.domain.repository.FeatureFlagRepository;
import com.nexora.system.domain.repository.SystemConfigRepository;
import com.nexora.system.domain.service.ConfigResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Nexora_System 模块装配。
 *
 * <p>只装配领域服务——领域对象本身不交给 Spring 管理，保持领域层不依赖容器。
 * 仓储实现与 Mapper 由各自的 {@code @Repository} / {@code @Mapper} 注解自动装配。
 *
 * <p><strong>显式指定 bean 名</strong>：每个模块都有一个 {@code ModuleConfiguration}
 * 放在模块根包，默认 bean 名都是 {@code moduleConfiguration}，在同一应用上下文里会抛
 * {@code ConflictingBeanDefinitionException} 导致启动失败（M02、M03 接入时都已踩过）。
 */
@Configuration(value = "systemModuleConfiguration", proxyBeanMethods = false)
public class ModuleConfiguration {

    /**
     * 两级配置的回落解析器。
     *
     * <p>本模块唯一的配置读取入口：系统参数与功能开关的「平台默认 + 租户覆盖」语义
     * 只在这里实现，其它地方一律通过它读取，避免出现「有的配置会回落、有的不会」。
     *
     * @param systemConfigRepository 系统参数仓储
     * @param featureFlagRepository  功能开关仓储
     * @return 解析器实例
     */
    @Bean
    public ConfigResolver configResolver(
            SystemConfigRepository systemConfigRepository,
            FeatureFlagRepository featureFlagRepository) {
        return new ConfigResolver(systemConfigRepository, featureFlagRepository);
    }
}
