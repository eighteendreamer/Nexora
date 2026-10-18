package com.nexora.deployment.infrastructure;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 专用执行线程池（{@code 01} D212 的「异步外壳」—— {@code start} 端点 202 即返，
 * 五段执行在这里跑）。
 *
 * <h2>⚠️ 为什么必须独立（而不是复用平台默认池或 HTTP 线程）</h2>
 * <p>一次发布可能跑几分钟（健康检查重试 3 × (30 + 5) = 105 秒，加上部署与备份）——
 * 占用 HTTP 线程会把接口拖死；占用平台默认异步池会和其它模块的短任务互相饿死。
 * 本池只跑 {@code DeployOrchestrationService} 的执行链。
 *
 * <h2>⚠️ 池大小 = 4（常量 —— 不配置化）</h2>
 * <p>真正的并发闸门在<strong>数据层</strong>（同一目标至多一条活跃发布 ——
 * {@code uk_deployment_release_active}）。池大小只是「同时最多几条发布在跑」的资源帽。
 * ⚠️ 与 M14 的 {@code O-54} 教训一致：<strong>不登记「不打算接线」的配置键</strong> ——
 * 池大小写成常量，就不存在「看起来可配、实际无效」的坑。
 *
 * <h2>⚠️ 线程名带前缀（{@code deploy-run-}）</h2>
 * <p>排障时 {@code jstack} / 日志一眼能认出是谁的线程（照平台既有手法）。
 */
@Configuration(value = "deployExecutorConfiguration", proxyBeanMethods = false)
public class DeployExecutorConfiguration {

    /** 池大小（见类注释的取舍）。 */
    private static final int POOL_SIZE = 4;

    /**
     * 部署执行链专用线程池。
     *
     * @return 线程池（应用关闭时 Spring 调 {@code shutdown}）
     */
    @Bean(name = "deployRunExecutor", destroyMethod = "shutdown")
    public ExecutorService deployRunExecutor() {
        AtomicInteger counter = new AtomicInteger(1);
        ThreadFactory factory =
                runnable -> {
                    Thread thread = new Thread(runnable, "deploy-run-" + counter.getAndIncrement());
                    thread.setDaemon(true);
                    return thread;
                };
        return Executors.newFixedThreadPool(POOL_SIZE, factory);
    }
}
