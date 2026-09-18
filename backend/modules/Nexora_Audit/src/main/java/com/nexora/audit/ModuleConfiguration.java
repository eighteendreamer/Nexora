package com.nexora.audit;

import com.nexora.audit.infrastructure.AuditProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Nexora_Audit 模块装配。
 *
 * <p><strong>为什么需要 {@code @EnableConfigurationProperties}</strong>：
 * {@link AuditProperties} 只标了 {@code @ConfigurationProperties}，
 * 既没有 {@code @Component} 也没有 {@code @Configuration}。这类类不会被组件扫描拾取，
 * 必须在某处显式启用，否则容器里没有它的 bean——而
 * {@code PostgresAuditArchiveStore} 构造器需要注入 {@code AuditSettings}，
 * 启动时会直接抛 {@code NoSuchBeanDefinitionException} 让整个应用起不来。
 *
 * <p>{@code AuditSettings} 是领域层定义的**读取端口**，
 * {@code AuditProperties} 实现了它。启用之后，按接口类型注入即可命中该 bean
 * （Java 的赋值兼容），因此这里不需要再写一个转发的 {@code @Bean} 方法——
 * 多一层转发只会多一处可能写错的地方。
 *
 * <p><strong>显式指定 bean 名</strong>：每个模块都有一个 {@code ModuleConfiguration}
 * 放在模块根包，默认 bean 名都是 {@code moduleConfiguration}，在同一应用上下文里会抛
 * {@code ConflictingBeanDefinitionException} 导致启动失败（M02、M03、M04 接入时都踩过）。
 */
@Configuration(value = "auditModuleConfiguration", proxyBeanMethods = false)
@EnableConfigurationProperties(AuditProperties.class)
public class ModuleConfiguration {
}
