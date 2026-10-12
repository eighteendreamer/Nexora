package com.nexora.monitor.infrastructure;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 本模块的调度开关。
 *
 * <h2>⚠️⚠️ 为什么本模块要<u>自己</u>声明 {@code @EnableScheduling}</h2>
 * <p>{@code MEMORY.md} 2.21 第 ④ 条（M20 的实测教训）：平台级的
 * {@code @EnableScheduling} 原本只在 <strong>M11</strong> 上 ——
 * 于是 M20 的定时任务在 M11 被禁用时<strong>静默停止</strong>：
 * 症状是「通知永远停在 {@code PENDING}」，而<strong>不报错、无测试红</strong>。
 *
 * <p>→ <strong>静默失效的那一类必须自己声明。</strong>
 * ⚠️ 重复 {@code @EnableScheduling} 是<strong>安全</strong>的 ——
 * Spring 按 {@code @Import} 去重，不会起两套调度器。
 *
 * <h2>⚠️ 本模块有三个独立的后台任务，但它们共用这一个开关</h2>
 * <p>分开声明只会让「哪几个真的被启用了」更难回答。
 */
@Configuration
@EnableScheduling
public class MonitorSchedulingConfiguration {
}
