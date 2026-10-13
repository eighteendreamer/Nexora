package com.nexora.database.infrastructure;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 本模块的调度开关与专用调度器（{@code 01} D109）。
 *
 * <h2>⚠️⚠️ 为什么本模块要<u>自己</u>声明 {@code @EnableScheduling}</h2>
 * <p>{@code MEMORY.md} 2.21 第 ④ 条（M20 的实测教训）：平台级的
 * {@code @EnableScheduling} 原本只在 M11 上 —— M20 的定时任务在 M11 被禁用时
 * <strong>静默停止</strong>。→ <strong>静默失效的那一类必须自己声明。</strong>
 * ⚠️ 重复 {@code @EnableScheduling} 是<strong>安全</strong>的（Spring 按 {@code @Import} 去重）。
 *
 * <h2>⚠️⚠️ 声明的是 {@code ScheduledExecutorService}，<u>不是</u> {@code TaskScheduler}</h2>
 * <p>与 M12/M13 逐字同款：Spring Boot 按类型提供平台默认 {@code taskScheduler}——
 * 本模块若声明一个 {@code TaskScheduler} bean，会按类型把它顶掉（别人的任务换调度器）。
 * {@code @Scheduled(scheduler = "...")} <strong>两种类型都接受</strong>，
 * 因此用后者可以「既拿到独立调度器、又不动平台默认」。
 *
 * <h2>⚠️ 为什么清理也要独立调度器</h2>
 * <p>清理是<strong>大删除</strong>（正在删除的行会持有锁、可能跑很久）——
 * 放在平台默认调度器上会拖慢其它模块的任务。参与「时间敏感」的只有它自己的 cron 节拍。
 */
@Configuration
@EnableScheduling
public class DatabaseSchedulerConfiguration {

    /** 清理任务的专用调度器 bean 名（{@code @Scheduled} 按名字找它）。 */
    public static final String HOUSEKEEPING_SCHEDULER = "databaseHousekeepingScheduler";

    /**
     * 清理调度器。
     *
     * @return 调度器（Spring 关闭时 shutdown —— **非守护线程**，显式关）
     */
    @Bean(name = HOUSEKEEPING_SCHEDULER, destroyMethod = "shutdown")
    public ScheduledExecutorService databaseHousekeepingScheduler() {
        AtomicInteger counter = new AtomicInteger();
        return Executors.newScheduledThreadPool(1, runnable -> {
            Thread thread = new Thread(runnable, "m17-housekeeping-" + counter.incrementAndGet());
            thread.setDaemon(false);
            return thread;
        });
    }
}
