package com.nexora.log.infrastructure;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 本模块的调度开关与两个专用调度器（{@code 01} D108）。
 *
 * <h2>⚠️⚠️ 为什么本模块要<u>自己</u>声明 {@code @EnableScheduling}</h2>
 * <p>{@code MEMORY.md} 2.21 第 ④ 条（M20 的实测教训）：平台级的
 * {@code @EnableScheduling} 原本只在 M11 上 —— M20 的定时任务在 M11 被禁用时
 * <strong>静默停止</strong>（「通知永远停在 PENDING」，不报错、无测试红）。
 * → <strong>静默失效的那一类必须自己声明。</strong>
 * ⚠️ 重复 {@code @EnableScheduling} 是<strong>安全</strong>的（Spring 按 {@code @Import} 去重）。
 *
 * <h2>⚠️⚠️ 两个任务<u>各要一个</u>调度器</h2>
 * <p>采集是 <strong>SSH 长任务</strong>（可达 90s），评估是 <strong>Loki 聚合查询</strong> ——
 * 共用一个线程池时，<strong>一台半死不活的机器会拖住所有评估</strong>
 * （症状：「告警不响了」，而根因在采集）。各给 1 个线程足够：
 * 两个任务各自<strong>串行</strong>是天性（一轮就是一轮）。
 *
 * <h2>⚠️⚠️ 声明的是 {@code ScheduledExecutorService}，<u>不是</u> {@code TaskScheduler}</h2>
 * <p>与 M12 逐字同款：Spring Boot 的 {@code TaskSchedulingAutoConfiguration} 按类型提供
 * 平台默认 {@code taskScheduler}——<strong>本模块若声明一个 {@code TaskScheduler} bean，
 * 会按类型把它顶掉</strong>（M10 的心跳、M20 的派发都会换调度器 —— 那是别人模块的行为）。
 * {@code @Scheduled(scheduler = "...")} <strong>两种类型都接受</strong>，
 * 因此用后者可以「既拿到独立调度器、又不动平台默认」。
 */
@Configuration
@EnableScheduling
public class LogSchedulingConfiguration {

    /** 采集任务的专用调度器 bean 名（{@code @Scheduled} 按名字找它）。 */
    public static final String INGEST_SCHEDULER = "logIngestScheduler";

    /** 评估任务的专用调度器 bean 名。 */
    public static final String EVALUATION_SCHEDULER = "logEvaluationScheduler";

    /**
     * 采集调度器。
     *
     * @return 调度器（Spring 关闭时 shutdown —— **非守护线程**，显式关）
     */
    @Bean(name = INGEST_SCHEDULER, destroyMethod = "shutdown")
    public ScheduledExecutorService logIngestScheduler() {
        AtomicInteger counter = new AtomicInteger();
        return Executors.newScheduledThreadPool(1, runnable -> {
            Thread thread = new Thread(runnable, "m13-ingest-" + counter.incrementAndGet());
            thread.setDaemon(false);
            return thread;
        });
    }

    /**
     * 评估调度器。
     *
     * @return 调度器
     */
    @Bean(name = EVALUATION_SCHEDULER, destroyMethod = "shutdown")
    public ScheduledExecutorService logEvaluationScheduler() {
        AtomicInteger counter = new AtomicInteger();
        return Executors.newScheduledThreadPool(1, runnable -> {
            Thread thread = new Thread(runnable, "m13-eval-" + counter.incrementAndGet());
            thread.setDaemon(false);
            return thread;
        });
    }
}
