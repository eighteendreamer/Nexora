package com.nexora.core.config;

import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.audit.LoggingAuditEventPublisher;
import com.nexora.core.feature.DefaultFeatureFlagService;
import com.nexora.core.feature.FeatureFlagProperties;
import com.nexora.core.feature.FeatureFlagService;
import com.nexora.core.module.ModuleProperties;
import com.nexora.core.module.ModuleRegistry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 平台核心能力装配。
 *
 * <p>对应实施文档 §10 M00 的业务清单：模块注册、Feature Flag、审计基础能力。
 *
 * <p>所有 Bean 均使用 {@code @ConditionalOnMissingBean}，
 * 以便后续由 M04 System / M01 Tenant / M05 Audit 模块用持久化实现整体替换。
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({ModuleProperties.class, FeatureFlagProperties.class})
public class NexoraCoreConfiguration {

    /**
     * 模块注册中心。
     *
     * @param properties 模块启停配置
     * @return 模块注册中心
     */
    @Bean
    @ConditionalOnMissingBean
    public ModuleRegistry moduleRegistry(ModuleProperties properties) {
        return new ModuleRegistry(properties);
    }

    /**
     * Feature Flag 服务。
     *
     * @param properties 开关配置
     * @return Feature Flag 服务
     */
    @Bean
    @ConditionalOnMissingBean
    public FeatureFlagService featureFlagService(FeatureFlagProperties properties) {
        return new DefaultFeatureFlagService(properties);
    }

    /**
     * 审计事件发布端口。在 M05 Audit 接入前使用日志兜底实现。
     *
     * @return 审计事件发布器
     */
    @Bean
    @ConditionalOnMissingBean
    public AuditEventPublisher auditEventPublisher() {
        return new LoggingAuditEventPublisher();
    }
}
