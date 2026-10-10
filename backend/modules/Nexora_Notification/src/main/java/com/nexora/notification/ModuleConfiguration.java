package com.nexora.notification;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Nexora_Notification 模块装配。
 *
 * <h2>⚠️⚠️ 本模块<u>自己</u>声明 {@code @EnableScheduling}</h2>
 * <p>平台的 {@code @EnableScheduling} 原本<strong>只在 M11（{@code Nexora_Server}）的
 * {@code ModuleConfiguration}</strong> 上。那意味着本模块的定时任务
 * （{@link com.nexora.notification.infrastructure.NotificationDispatchJob}）
 * <strong>在 M11 被禁用时会静默停止</strong> ——
 * 而「定时任务不再运行」的症状是「通知永远停在 PENDING」，
 * <strong>不报错、也不会有任何测试红</strong>（{@code MEMORY.md}：静默失效）。
 *
 * <p>⚠️ 重复 {@code @EnableScheduling} 是安全的：Spring 按 {@code @Import} 的类去重，
 * 而 {@code taskScheduler} bean 由 {@code TaskSchedulingAutoConfiguration}
 * 在 {@code @ConditionalOnMissingBean} 下创建 —— <strong>仍然只有一个</strong>。
 *
 * <h2>⚠️ 显式指定 bean 名</h2>
 * <p>每个模块的 {@code ModuleConfiguration} 默认 bean 名都是 {@code moduleConfiguration}，
 * 在同一上下文里会抛 {@code ConflictingBeanDefinitionException}（M02–M08 都踩过）。
 * 因此按平台约定写成 {@code notificationModuleConfiguration}。
 */
@Configuration(value = "notificationModuleConfiguration", proxyBeanMethods = false)
@EnableScheduling
public class ModuleConfiguration {
}
