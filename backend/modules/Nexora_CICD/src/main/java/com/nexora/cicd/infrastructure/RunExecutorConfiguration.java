package com.nexora.cicd.infrastructure;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 专用执行线程池（{@code 01} D101 的「异步外壳」——触发端点 202 即返，执行在这里跑）。
 *
 * <h2>⚠️ 为什么必须独立（而不是复用平台默认池或 HTTP 线程）</h2>
 * <p>构建步骤是<strong>分钟级</strong>的（M10 门面 javadoc 的预警逐字）——占用 HTTP 线程
 * 会把接口拖死；占用平台默认异步池会和其它模块的短任务互相饿死。
 * 本池只跑 {@code RunOrchestrationService} 的执行链。
 *
 * <h2>⚠️ 池大小 = 4（常量——不配置化）</h2>
 * <p>真正的并发闸门在<strong>数据层</strong>（同一 pipeline 至多一个活跃 run——
 * {@code uk_ci_run_active}）+ 租户级上限（{@code CiSettings.maxConcurrentRuns}）。
 * 池大小只是「同时最多几条 run 在跑」的资源帽——超出部分在<strong>提交前</strong>被
 * 闸门挡住（不是排队）；4 对 v1 的量级足够，登记为可调项。
 *
 * <h2>⚠️ 线程名带前缀（{@code ci-run-}）</h2>
 * <p>排障时 {@code jstack} / 日志一眼能认出是谁的线程（照平台既有手法）。
 */
@Configuration(value = "ciRunExecutorConfiguration", proxyBeanMethods = false)
public class RunExecutorConfiguration {

    /** 池大小（见类注释的取舍）。 */
    private static final int POOL_SIZE = 4;

    /**
     * 执行链专用线程池。
     *
     * @return 线程池（应用关闭时 Spring 调 {@code shutdown}）
     */
    @Bean(name = "ciRunExecutor", destroyMethod = "shutdown")
    public ExecutorService ciRunExecutor() {
        AtomicInteger counter = new AtomicInteger(1);
        ThreadFactory factory =
                runnable -> {
                    Thread thread = new Thread(runnable, "ci-run-" + counter.getAndIncrement());
                    thread.setDaemon(true);
                    return thread;
                };
        return Executors.newFixedThreadPool(POOL_SIZE, factory);
    }
}
