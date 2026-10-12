package com.nexora.server.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.repository.ServerCommandLogRepository;
import com.nexora.server.domain.repository.ServerMetricSampleRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 例行清理任务（滚动删除过期的观测数据与命令日志）。
 *
 * <h2>⚠️⚠️ 它存在的直接原因：两个 {@code deleteOlderThan} <u>从未被调用过</u></h2>
 * <p>{@link ServerMetricSampleRepository#deleteOlderThan} 与
 * {@link ServerCommandLogRepository#deleteOlderThan} 在 M10 交付时就已实现，
 * 但<strong>没有任何生产调用方</strong>（M12 的联调期发现；{@code Nexora_Monitor/PROGRESS}
 * 与 {@code Nexora_Log/01-module-design.md} §3.4 逐字登记）—— 即
 * 「7 天保留 / 90 天滚动」<strong>从未真的执行</strong>，两张表无界增长。
 *
 * <p>⚠️ M13 把它从「观察项」<strong>升级为运行前提</strong>：日志采集经
 * {@code ServerExecutionFacade} 执行（{@code CommandOrigin.SCHEDULER}），
 * 每轮都写一条命令日志 —— <strong>不清理 = 持续膨胀</strong>。
 * 本任务把两个既有方法<strong>接上调度</strong>（不改它们的语义，一字未动）。
 *
 * <h2>保留期（两个不同的数字，出处逐条）</h2>
 * <ul>
 *   <li><strong>指标样本 7 天</strong> —— {@code 00-scope} D4 / {@code 03-database-design} §3.6
 *       （「应用层，每天一次」；长期存储与降采样是 M12 的职责）；</li>
 *   <li><strong>命令日志 90 天</strong> —— {@code 03-database-design} §3.7
 *       （⚠️ 它在 §8.1 第 4 条仍带「暂定」标记 —— 用设计值先把机制接上是安全侧；
 *       将来要调，改本类的两个参数/属性即可，<strong>只有一个可信实现</strong>）。</li>
 * </ul>
 * <p>⚠️ 两者都走 Spring 属性（可部署级调整，与 {@code nexora.server.heartbeat.interval-seconds}
 * 同一手法）；<strong>危险值（≤ 0）夹回默认 + WARN</strong> ——
 * 0 天保留期会把全表一次删空，且<strong>不可逆</strong>。
 *
 * <h2>⚠️ 本任务<u>不</u>写审计</h2>
 * <p>与心跳任务同一条判据：<strong>高频（每天）、无用户动作</strong>。
 * 失败写<strong>应用日志</strong>（WARN），不进审计。
 *
 * <h2>⚠️ 两个删除<u>独立</u>容错</h2>
 * <p>指标清理失败<strong>不应阻塞</strong>命令日志清理（反之亦然）—— 两张表互不依赖；
 * 共用一个 try 会让「指标表被锁住」顺带把日志行也留在库里。
 */
@Component("serverHousekeepingTask")
public class ServerHousekeepingTask {

    private static final Logger LOG = LoggerFactory.getLogger(ServerHousekeepingTask.class);

    /** 指标样本保留期缺省（天）—— {@code 00-scope} D4。 */
    static final int DEFAULT_METRIC_RETENTION_DAYS = 7;

    /** 命令日志保留期缺省（天）—— {@code 03-database-design} §3.7。 */
    static final int DEFAULT_COMMAND_LOG_RETENTION_DAYS = 90;

    private final ServerMetricSampleRepository metricSampleRepository;
    private final ServerCommandLogRepository commandLogRepository;
    private final int metricRetentionDays;
    private final int commandLogRetentionDays;

    /**
     * 构造（保留期在建构造时<strong>夹取</strong>——危险值在这里就被挡住，方法里不再判）。
     *
     * @param metricSampleRepository    指标样本仓储
     * @param commandLogRepository      命令日志仓储
     * @param metricRetentionDays       指标样本保留期（天）；缺省 7
     * @param commandLogRetentionDays   命令日志保留期（天）；缺省 90
     */
    public ServerHousekeepingTask(
            ServerMetricSampleRepository metricSampleRepository,
            ServerCommandLogRepository commandLogRepository,
            @Value("${nexora.server.housekeeping.metric-retention-days:7}")
            int metricRetentionDays,
            @Value("${nexora.server.housekeeping.command-log-retention-days:90}")
            int commandLogRetentionDays) {
        this.metricSampleRepository = metricSampleRepository;
        this.commandLogRepository = commandLogRepository;
        this.metricRetentionDays = sanitize(
                metricRetentionDays, DEFAULT_METRIC_RETENTION_DAYS, "metric-retention-days");
        this.commandLogRetentionDays = sanitize(
                commandLogRetentionDays, DEFAULT_COMMAND_LOG_RETENTION_DAYS,
                "command-log-retention-days");
    }

    /**
     * 跑一轮清理（<strong>每天一次</strong>）。
     *
     * <p>⚠️ {@code fixedDelay}（上一轮结束后再计时）而不是 {@code fixedRate}：
     * 与心跳、M12 聚合同一条理由 —— 但这里更直白：<strong>删除是写操作</strong>，
     * 两轮重叠没有意义。
     * <p>⚠️ 首次延迟 150 秒：让应用先完成启动（迁移 / 权限注册 / 连接池预热），
     * 且排在心跳（30s）与 M12 聚合（45s）之后 —— 清理是最低优先级的一类。
     */
    @Scheduled(
            fixedDelayString = "${nexora.server.housekeeping.interval-seconds:86400}000",
            initialDelayString = "150000")
    public void purgeExpired() {
        // ⚠️ 一轮共用一个 now：两个 cutoff 由同一个时刻算出 ——
        //    各算各的会让两个 cutoff 相差 83 天「差几毫秒」（单测实测到的），
        //    而「同一轮清理用同一个时间基准」本身也是更正确的语义。
        Instant now = Instant.now();
        purgeMetricSamples(now);
        purgeCommandLogs(now);
    }

    /**
     * 清理过期的指标样本（7 天）。
     *
     * <p>⚠️ 边界是<strong>严格早于</strong> cutoff（仓储实现用 {@code lt}）——
     * 「恰好等于 cutoff」的行保留（`MEMORY.md`：边界数据要真构成边界）。
     *
     * @param now 本轮的时间基准
     */
    private void purgeMetricSamples(Instant now) {
        try {
            Instant cutoff = now.minus(metricRetentionDays, ChronoUnit.DAYS);
            int deleted = metricSampleRepository.deleteOlderThan(cutoff);
            if (deleted > 0) {
                LOG.info("M10 清理：删除指标样本 {} 行（早于 {}，保留 {} 天）",
                        deleted, cutoff, metricRetentionDays);
            }
        } catch (NexoraException | DataAccessException e) {
            // ⚠️ 只捕**可预期的两类**（领域拒绝 / 连接抖动）；未预期的异常**不吞** ——
            //    让它冒到调度器（Spring 记 ERROR 并继续调度），否则真正的问题再也不出现
            //    （与 M12 聚合、M20 派发任务同款）。
            LOG.warn("M10 清理指标样本失败（下一轮继续尝试）：{}", e.getMessage(), e);
        }
    }

    /**
     * 清理过期的命令日志（90 天）。
     *
     * @param now 本轮的时间基准（与指标清理<strong>同一个</strong>）
     */
    private void purgeCommandLogs(Instant now) {
        try {
            Instant cutoff = now.minus(commandLogRetentionDays, ChronoUnit.DAYS);
            int deleted = commandLogRepository.deleteOlderThan(cutoff);
            if (deleted > 0) {
                LOG.info("M10 清理：删除命令日志 {} 行（早于 {}，保留 {} 天）",
                        deleted, cutoff, commandLogRetentionDays);
            }
        } catch (NexoraException | DataAccessException e) {
            LOG.warn("M10 清理命令日志失败（下一轮继续尝试）：{}", e.getMessage(), e);
        }
    }

    /**
     * 保留期取值夹取（危险值 → 默认 + WARN）。
     *
     * @param days     配置值
     * @param fallback 缺省值
     * @param key      配置键名（WARN 里用）
     * @return 安全值
     */
    private static int sanitize(int days, int fallback, String key) {
        if (days <= 0) {
            LOG.warn("M10 清理：{}={} 非法（必须为正）——夹回默认 {} 天。"
                    + "0 天保留期会把全表一次删空，且不可逆",
                    key, days, fallback);
            return fallback;
        }
        return days;
    }
}
