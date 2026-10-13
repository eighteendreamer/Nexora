package com.nexora.database.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.domain.repository.QueryHistoryRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 查询历史清理（{@code 01} D109 —— 专用调度器，每天一次）。
 *
 * <h2>⚠️ 历史是 append-only，唯一的删除路径就是这里</h2>
 * <p>{@code database_query_history} 没有 {@code deleted_at}（不软删），
 * 只有按保留期的<strong>时间界删除</strong>（{@code created_at < cutoff}）——
 * 「SQL 原文保留 30 天」这个产品承诺的唯一落点。
 * 不跑这个任务的后果是表无界增长（与 M10 的「两个 deleteOlderThan 从未被调用」同型的坑，
 * 那次是 M12 联调期才发现的）。
 *
 * <h2>⚠️ 保留期是<u>租户级</u>配置（每个租户各自的 cutoff）</h2>
 * <p>先取去重后的租户清单，再逐租户读它自己的保留期算 cutoff ——
 * 全局一个 cutoff 会把「配了 7 天」的租户的数据按别人的 30 天删/留（错向静默）。
 *
 * <h2>⚠️ 三个纪律</h2>
 * <ul>
 *   <li><strong>每轮共享一个 {@code now}</strong>（所有 cutoff 同一时间基准）；</li>
 *   <li><strong>逐租户独立容错</strong>：一个租户删除失败不阻塞其它租户（各自 try/catch）；</li>
 *   <li><strong>不写审计</strong>（每天、无用户动作 —— 与心跳/清理同判据）；失败 WARN 留痕。</li>
 * </ul>
 */
@Component("databaseHousekeepingTask")
public class DatabaseHousekeepingTask {

    private static final Logger LOG = LoggerFactory.getLogger(DatabaseHousekeepingTask.class);

    /** 每轮最多处理的租户数保护（异常数据防御——超出说明租户表被打爆，WARN 并继续）。 */
    private static final int MAX_TENANTS_PER_ROUND = 10_000;

    private final QueryHistoryRepository historyRepository;

    private final DatabaseSettings settings;

    /**
     * 构造。
     *
     * @param historyRepository 历史仓储（唯一删除入口）
     * @param settings          配置读取（租户级保留期）
     */
    public DatabaseHousekeepingTask(QueryHistoryRepository historyRepository, DatabaseSettings settings) {
        this.historyRepository = historyRepository;
        this.settings = settings;
    }

    /**
     * 跑一轮清理（<strong>每天一次</strong>；首次延迟 180 秒 —— 排在迁移/权限注册/心跳之后）。
     *
     * <p>⚠️ {@code fixedDelay}（上一轮结束后再计时）——删除是写操作，两轮重叠没有意义。
     */
    @Scheduled(
            scheduler = DatabaseSchedulerConfiguration.HOUSEKEEPING_SCHEDULER,
            fixedDelayString = "${nexora.database.housekeeping.interval-seconds:86400}000",
            initialDelayString = "180000")
    public void purgeExpiredHistory() {
        // ⚠️ 一轮共用一个 now：所有租户的 cutoff 由同一个时刻算出
        Instant now = Instant.now();
        List<Long> tenantIds = historyRepository.findDistinctTenantIds();
        if (tenantIds.size() > MAX_TENANTS_PER_ROUND) {
            LOG.warn("历史清理：租户数 {} 超过单轮保护上限 {}，本轮只处理前 {} 个",
                    tenantIds.size(), MAX_TENANTS_PER_ROUND, MAX_TENANTS_PER_ROUND);
            tenantIds = tenantIds.subList(0, MAX_TENANTS_PER_ROUND);
        }
        int totalDeleted = 0;
        for (Long tenantId : tenantIds) {
            // ⚠️ 逐租户独立容错：一个租户失败不阻塞其它租户。
            //    只捕**可预期的两类**（领域拒绝 / 连接抖动）；未预期的异常**不吞** ——
            //    让它冒到调度器（Spring 记 ERROR 并继续调度），否则真正的问题再也不出现
            //    （与 M10 清理任务逐字同款）。
            try {
                int retentionDays = settings.historyRetentionDays(tenantId);
                Instant cutoff = now.minus(retentionDays, ChronoUnit.DAYS);
                totalDeleted += historyRepository.deleteBefore(tenantId, cutoff);
            } catch (NexoraException | DataAccessException ex) {
                // 不吞错：WARN 带租户与上下文，其余租户继续
                LOG.warn("历史清理失败（租户 {}）——本轮跳过该租户，下轮重试：{}",
                        tenantId, ex.getMessage(), ex);
            }
        }
        if (totalDeleted > 0) {
            LOG.info("历史清理完成：{} 个租户，删除 {} 行（基准时刻 {}）", tenantIds.size(), totalDeleted, now);
        }
    }
}
