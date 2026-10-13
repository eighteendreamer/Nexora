package com.nexora.cicd.infrastructure;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 本模块的调度开关与两个专用调度器（{@code 01} D108/D109）。
 *
 * <h2>⚠️⚠️ 自己声明 {@code @EnableScheduling}</h2>
 * <p>{@code MEMORY.md} 2.21④（M20 的实测教训）：平台级的 {@code @EnableScheduling}
 * 原本只在 M11 上——依赖别人的开关会**静默失效**（「定时任务永远不跑」，不报错、无测试红）。
 * → 静默失效的那一类必须自己声明。⚠️ 重复 {@code @EnableScheduling} 是安全的。
 *
 * <h2>⚠️⚠️ 两个任务各要一个调度器</h2>
 * <p>到期扫描是**每分钟**的轻量判定；保留期清理是**每天**的批量删除——
 * 共用线程池时，一次大批量删除会拖住扫描（症状：「定时触发晚了几分钟」）。
 * 各给 1 个线程足够（两个任务各自串行是天性——一轮就是一轮）。
 *
 * <h2>⚠️ 声明的是 {@code ScheduledExecutorService}，不是 {@code TaskScheduler}</h2>
 * <p>照 M12/M13 逐字同款：声明 {@code TaskScheduler} 类型的 bean 会**顶掉平台默认**
 * （M10 心跳、M20 派发都会换调度器——那是别人模块的行为）；
 * {@code @Scheduled(scheduler = "...")} 两种类型都接受。
 */
@Configuration(value = "ciSchedulerConfiguration", proxyBeanMethods = false)
@EnableScheduling
public class CiSchedulerConfiguration {

    /** 到期扫描的专用调度器 bean 名。 */
    public static final String SCAN_SCHEDULER = "ciScheduleScanner";

    /** 保留期清理的专用调度器 bean 名。 */
    public static final String HOUSEKEEPING_SCHEDULER = "ciHousekeepingScheduler";

    /**
     * 到期扫描调度器。
     *
     * @return 调度器（Spring 关闭时 shutdown——**非守护线程**，显式关）
     */
    @Bean(name = SCAN_SCHEDULER, destroyMethod = "shutdown")
    public ScheduledExecutorService ciScheduleScanner() {
        AtomicInteger counter = new AtomicInteger();
        return Executors.newScheduledThreadPool(1, runnable -> {
            Thread thread = new Thread(runnable, "m14-scan-" + counter.incrementAndGet());
            thread.setDaemon(false);
            return thread;
        });
    }

    /**
     * 保留期清理调度器。
     *
     * @return 调度器
     */
    @Bean(name = HOUSEKEEPING_SCHEDULER, destroyMethod = "shutdown")
    public ScheduledExecutorService ciHousekeepingScheduler() {
        AtomicInteger counter = new AtomicInteger();
        return Executors.newScheduledThreadPool(1, runnable -> {
            Thread thread = new Thread(runnable, "m14-housekeep-" + counter.incrementAndGet());
            thread.setDaemon(false);
            return thread;
        });
    }
}
