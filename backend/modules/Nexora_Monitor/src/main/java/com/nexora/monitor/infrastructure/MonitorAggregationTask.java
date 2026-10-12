package com.nexora.monitor.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.monitor.application.MetricRollupService;
import com.nexora.monitor.domain.model.Granularity;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 聚合任务（{@code 01-module-design.md} D102 / D103）。
 *
 * <h2>⚠️ {@code fixedDelay} 而不是 {@code fixedRate}</h2>
 * <p>{@code fixedRate} 在上一轮未结束时<strong>会并发起下一轮</strong> ——
 * 两轮同时 upsert 同一批桶虽然被唯一约束挡住（{@code MEMORY.md} 4.15 的同族），
 * 但会白白消耗连接与 CPU。与 M10 的心跳同一条理由。
 *
 * <h2>⚠️ 首次延迟 45 秒</h2>
 * <p>让应用先完成启动（Flyway 迁移、权限注册、连接池预热）——
 * 否则第一次聚合会与启动<strong>竞争数据库连接</strong>。
 *
 * <h2>⚠️ 本任务<u>不</u>写审计</h2>
 * <p>与 M10 的采集同一判据：<strong>高频、无用户动作</strong>。
 * 每分钟一条审计，一年就是 52 万行，而它们<strong>不回答任何「谁做了什么」</strong>。
 * 失败写<strong>应用日志</strong>（WARN/ERROR），不进审计。
 */
@Component("monitorAggregationTask")
public class MonitorAggregationTask {

    private static final Logger LOG = LoggerFactory.getLogger(MonitorAggregationTask.class);

    private final MetricRollupService rollupService;

    /**
     * 构造。
     *
     * @param rollupService 聚合服务
     */
    public MonitorAggregationTask(MetricRollupService rollupService) {
        this.rollupService = rollupService;
    }

    /**
     * 跑一轮聚合。
     *
     * <p>⚠️ <strong>异常必须在这里兜住</strong>：一个未捕获的异常会让
     * {@code fixedDelay} 的后续调度<strong>继续</strong>（Spring 不会停掉任务），
     * 但日志里会多出一条很长的堆栈；而<strong>下一轮会自己把漏掉的桶补上</strong>
     * （D103 的回看窗口）—— 因此这里只需要<strong>记清楚</strong>，不需要重试。
     */
    @Scheduled(
            fixedDelayString = "${nexora.monitor.aggregation.interval-seconds:60}000",
            initialDelayString = "45000")
    public void aggregate() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        try {
            int written = rollupService.aggregateOnce(now);
            if (written > 0) {
                LOG.debug("M12 聚合完成：写入 {} 个桶（{}）", written, now);
            }
        } catch (NexoraException | DataAccessException e) {
            // ⚠️ 不回滚、不重试：下一轮的回看窗口会把这一轮漏掉的桶补上。
            // ⚠️ 只捕**可预期的两类**（领域拒绝 / 连接抖动）；未预期的异常**不吞** ——
            //    让它冒到调度器（Spring 记 ERROR 并继续调度），否则真正的问题再也不出现
            //    （与 M20 `NotificationDispatchJob.guarded()`、M10 `ServerHeartbeatTask` 同款）。
            LOG.warn("M12 聚合失败（下一轮会补算回看窗口内的桶）：{}", e.getMessage(), e);
        }
    }

    /**
     * 清理过期桶（{@code §59} 的三条保留期）。
     *
     * <p>⚠️ 保留期<strong>将来要走 M04 的租户配置</strong>（{@code 00-scope} D9）——
     * 本阶段用<strong>应用属性</strong>作为缺省值，且<strong>如实登记</strong>
     * 「尚未按租户生效」（{@code 00-scope} §9.1）。
     *
     * <p>⚠️ 每小时一次而不是每分钟：保留期是<strong>天</strong>级的，
     * 每分钟扫一次是纯浪费（而 PG 的 {@code DELETE} <strong>不支持 {@code LIMIT}</strong>，
     * 分批删要先查 id 再按 id 删）。
     */
    @Scheduled(
            fixedDelayString = "${nexora.monitor.retention.interval-seconds:3600}000",
            initialDelayString = "120000")
    public void purgeExpired() {
        Instant now = Instant.now();
        purge(Granularity.M5, now.minus(30, ChronoUnit.DAYS));
        purge(Granularity.H1, now.minus(180, ChronoUnit.DAYS));
        purge(Granularity.D1, now.minus(730, ChronoUnit.DAYS));
    }

    /**
     * 清一个档位。
     *
     * @param granularity 档位
     * @param cutoff      早于此时刻的桶被删
     */
    private void purge(Granularity granularity, Instant cutoff) {
        try {
            int deleted = rollupService.purgeOlderThan(granularity, cutoff);
            if (deleted > 0) {
                LOG.info("M12 清理 {} 档位的过期桶：{} 行（早于 {}）", granularity, deleted, cutoff);
            }
        } catch (NexoraException | DataAccessException e) {
            // ⚠️ 只捕可预期的两类（同 `aggregate()`）；未预期的让它冒到调度器。
            LOG.warn("M12 清理 {} 档位失败：{}", granularity, e.getMessage(), e);
        }
    }
}
