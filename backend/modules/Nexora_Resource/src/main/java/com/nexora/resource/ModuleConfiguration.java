package com.nexora.resource;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Nexora_Resource 模块装配。
 *
 * <h2>⚠️ 显式指定 bean 名</h2>
 * <p>每个模块都有一个 {@code ModuleConfiguration} 放在模块根包，
 * 默认 bean 名都是 {@code moduleConfiguration}，在同一应用上下文里会抛
 * {@code ConflictingBeanDefinitionException} 导致启动失败
 * （M02–M08 接入时都踩过）。因此这里显式写成 {@code resourceModuleConfiguration}。
 *
 * <p>{@code proxyBeanMethods = false}：本类不调用自身的 {@code @Bean} 方法。
 *
 * <h2>⚠️⚠️ 本类<u>不加</u> {@code @EnableAsync}（**与设计稿不同，已回写**）</h2>
 * <p>{@code 01-module-design} §4.3 原写「加 {@code @EnableAsync} + 专用执行器」。
 * <p>⚠️ 但 {@code DiscoveryService} <strong>不</strong>用 {@code @Async} ——
 * 它<strong>注入 {@link Executor} 并显式 {@code executor.execute(...)}</strong>。
 * <p>原因：{@code @Async} 依赖<strong>代理</strong>，而
 * 「本类自己调用本类的方法」会<strong>绕过代理</strong>（与 {@code @Transactional} 同一个坑）。
 * 显式提交任务没有这个问题。
 *
 * <p><strong>因此 {@code @EnableAsync} 是一个「没有消费者的全局开关」——
 * 不加。</strong>
 * <p><strong>判据：一个全局开关，如果没有消费者，它带来的只有「别人以为它有用」。</strong>
 *
 * <h2>⚠️⚠️ 为什么用专用执行器而不是 Spring 的默认</h2>
 * <p>Spring 的默认 {@code SimpleAsyncTaskExecutor} <strong>每次新建一个线程且不复用</strong> ——
 * 而发现是<strong>可能被高频触发</strong>的操作（{@code resource:discover}），
 * 它会把线程数打满。
 *
 * <h2>⚠️⚠️ 队列满了为什么用 {@code CallerRunsPolicy}</h2>
 * <p>{@code AbortPolicy}（默认）会抛 {@code RejectedExecutionException} ——
 * 而它会变成一个<strong>用户看不懂的 500</strong>。
 * <p>{@code CallerRunsPolicy} 让<strong>提交任务的线程自己执行</strong> ——
 * 也就是「调用方慢下来」。发现是低频的，慢下来是可接受的；
 * 而「看不懂的 500」不可接受。
 *
 * <p><strong>判据：拒绝策略的取舍不是「丢不丢任务」，而是「失败得更响还是更慢」——
 * 对一个后台任务，选更慢。</strong>
 */
@Configuration(value = "resourceModuleConfiguration", proxyBeanMethods = false)
public class ModuleConfiguration {

    /** 核心线程数（发现是**低频**的，2 个并发足够）。 */
    private static final int CORE_POOL_SIZE = 2;

    /** 最大线程数。 */
    private static final int MAX_POOL_SIZE = 4;

    /** 队列容量。 */
    private static final int QUEUE_CAPACITY = 50;

    /** 空闲线程存活秒数。 */
    private static final int KEEP_ALIVE_SECONDS = 60;

    /**
     * 发现任务的专用执行器。
     *
     * <p>⚠️ 线程名前缀 {@code nexora-resource-discovery-} ——
     * <strong>排查时一眼能认出是谁的线程</strong>
     * （默认的 {@code task-N} 在 jstack 里完全看不出归属）。
     *
     * @return 执行器
     */
    @Bean("nexoraResourceDiscoveryExecutor")
    public Executor nexoraResourceDiscoveryExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(CORE_POOL_SIZE);
        executor.setMaxPoolSize(MAX_POOL_SIZE);
        executor.setQueueCapacity(QUEUE_CAPACITY);
        executor.setKeepAliveSeconds(KEEP_ALIVE_SECONDS);
        executor.setThreadNamePrefix("nexora-resource-discovery-");
        // ⚠️ 见类注释：CallerRunsPolicy 让调用方慢下来，而不是给用户一个看不懂的 500
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        // ⚠️ 优雅关闭：等在跑的发现结束（最多 120s），而不是直接打断 ——
        //    直接打断会在远端留下跑了一半的脚本
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(130);
        executor.initialize();
        return executor;
    }

    /**
     * 事务模板（<strong>给 {@code DiscoveryService} 显式划事务边界用</strong>）。
     *
     * <p>⚠️ 为什么用 {@code TransactionTemplate} 而不是 {@code @Transactional}：
     * {@code DiscoveryService.executeRun} 是<strong>本类自己调用的</strong>
     * （从异步任务里），而 {@code @Transactional} 靠<strong>代理</strong>生效 ——
     * <strong>自调用会绕过代理，事务静默不生效</strong>。
     * <p>⚠️ 那是<strong>最危险的一类缺陷</strong>：代码看起来「有事务」，而实际没有 ——
     * 表现为「中途失败时留下半截数据」，而<strong>不报错</strong>。
     *
     * @param transactionManager 事务管理器（由 Spring Boot 自动装配）
     * @return 事务模板
     */
    @Bean("nexoraResourceTransactionTemplate")
    public TransactionTemplate nexoraResourceTransactionTemplate(
            PlatformTransactionManager transactionManager) {
        return new TransactionTemplate(transactionManager);
    }
}
