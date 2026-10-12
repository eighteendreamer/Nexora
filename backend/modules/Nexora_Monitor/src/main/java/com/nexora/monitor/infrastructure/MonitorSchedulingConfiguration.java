package com.nexora.monitor.infrastructure;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 本模块的调度开关与专用调度器。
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
 * <h2>⚠️⚠️ 探测任务要有<u>自己的</u>调度器（{@code 01} D106）</h2>
 * <p>探测是<strong>出站 I/O</strong>（HTTP / TCP），会慢、会挂。
 * 若与聚合任务共用线程，<strong>一个卡住的探测会拖住聚合</strong> ——
 * 症状是「曲线停更」，而根因在探测。
 *
 * <h2>⚠️⚠️ 为什么声明的是 {@code ScheduledExecutorService} 而<u>不是</u> {@code TaskScheduler}</h2>
 * <p>⚠️ <strong>这是一处刻意的类型选择，不是随手写的</strong>：
 * <ul>
 *   <li>Spring Boot 的 {@code TaskSchedulingAutoConfiguration} 用
 *       {@code @ConditionalOnMissingBean(TaskScheduler.class)} 提供<strong>平台默认的
 *       {@code taskScheduler}</strong>（由 M10 的 {@code @EnableScheduling} 触发）。
 *       ⚠️ 本模块若声明一个 {@code TaskScheduler} bean，会<strong>按类型</strong>把那个默认 bean
 *       <strong>顶掉</strong> → M10 的心跳、M20 的派发<strong>都会换调度器</strong>
 *       （而那是<strong>别人模块的行为</strong>，本模块不该改）。</li>
 *   <li>而 {@code @Scheduled(scheduler = "...")} <strong>两种类型都接受</strong>
 *       （{@code TaskScheduler} 与 {@code ScheduledExecutorService}），
 *       因此用后者可以<strong>既拿到独立调度器、又不动平台默认</strong>。</li>
 * </ul>
 * <p>⚠️ M11 的 {@code DiscoveryService} 记过一条同族教训（2026-10-04 实测）：
 * {@code ThreadPoolTaskScheduler} <strong>也实现了 {@code Executor}</strong>，
 * 于是「按类型注入 {@code Executor}」会
 * {@code NoUniqueBeanDefinitionException: ... found 2: nexoraResourceDiscoveryExecutor, taskScheduler}。
 * → <strong>{@code Executor} 是一个「很多框架 bean 都会实现」的宽类型，一律按名字注入。</strong>
 * （本模块声明的是 {@code ScheduledExecutorService}，它<strong>也是</strong> {@code Executor} ——
 * 已核对：全仓<strong>没有</strong>按类型注入 {@code java.util.concurrent.Executor} 的地方，
 * 因此不会制造新的歧义。）
 */
@Configuration
@EnableScheduling
public class MonitorSchedulingConfiguration {

    /**
     * 探测任务专用调度器的 <strong>bean 名</strong>（{@code @Scheduled} 按名字找它）。
     */
    public static final String PROBE_SCHEDULER = "monitorProbeScheduler";

    /**
     * 探测任务的专用调度器。
     *
     * <p>⚠️ 线程数 <strong>2</strong>：探测是 I/O 密集的，一个线程足够跑；给 2 是为了
     * 「一个探测在等超时」时不至于让整批探测排队（而<strong>不是</strong>为了并发更多探测 ——
     * 并发探测会同时对多个目标发起连接，那不是本模块想要的）。
     *
     * <p>⚠️ 线程名带 {@code m12-probe-}：出问题时从线程名就能看出是谁。
     *
     * @return 调度器（<strong>由 Spring 在关闭时 shutdown</strong>）
     */
    @Bean(name = PROBE_SCHEDULER, destroyMethod = "shutdown")
    public ScheduledExecutorService monitorProbeScheduler() {
        AtomicInteger counter = new AtomicInteger();
        return Executors.newScheduledThreadPool(
                2, runnable -> {
                    Thread thread = new Thread(runnable, "m12-probe-" + counter.incrementAndGet());
                    // ⚠️ 非守护线程：让 Spring 的关闭流程显式 shutdown，
                    //    而不是随 JVM 退出被掐断（探测是出站 I/O，半途被掐会留下半开的连接）。
                    thread.setDaemon(false);
                    return thread;
                });
    }
}
