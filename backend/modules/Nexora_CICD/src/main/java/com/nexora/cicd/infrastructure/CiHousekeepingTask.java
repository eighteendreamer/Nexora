package com.nexora.cicd.infrastructure;

import com.nexora.cicd.domain.repository.CiRunLogRepository;
import com.nexora.cicd.domain.repository.PipelineRevisionRepository;
import com.nexora.cicd.domain.repository.PipelineRunRepository;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 保留期清理（{@code 01} D109 —— 专用调度器，每天一次）。
 *
 * <h2>⚠️ 三类对象的唯一删除路径都是这里</h2>
 * <p>{@code ci_run} / {@code ci_run_log} / {@code ci_pipeline_revision} 都**不软删**——
 * 只有按保留期的**时间界删除**（{@code created_at < cutoff}）。
 * 「运行日志保留 30 天」这个产品承诺的唯一落点。
 *
 * <h2>⚠️ 保留期是<u>租户级</u>配置（每个租户各自的 cutoff）</h2>
 * <p>先取去重后的租户清单（从 {@code ci_run}——它是最外层的生命周期锚），
 * 再逐租户读它自己的保留期算 cutoff——全局一个 cutoff 会把「配了 7 天」的租户
 * 按别人的 30 天删/留（错向静默）。
 *
 * <h2>⚠️ 删除顺序：日志 → run → 旧修订</h2>
 * <p>先删子（日志），再删父（run）；修订最后（它服务 run 的溯源——等 run 都清了再清）。
 * ⚠️ **修订的保留有额外约束**：正在跑的 run 引用的修订不能被删——但清理按
 * {@code created_at} 判界（30 天前保存的修订），而 run 执行发生在触发后的秒级——
 * 不存在「run 还活着而它的修订超期」的现实路径（登记该推理）。
 *
 * <h2>⚠️ 三个纪律（照 M17 逐字）</h2>
 * <ul>
 *   <li>每轮共享一个 {@code now}（所有 cutoff 同一时间基准）；</li>
 *   <li>逐租户独立容错（一个租户失败不阻塞其它租户）；</li>
 *   <li>不写审计（每天、无用户动作）；失败 WARN 留痕。</li>
 * </ul>
 */
@Component("ciHousekeepingTask")
public class CiHousekeepingTask {

    private static final Logger log = LoggerFactory.getLogger(CiHousekeepingTask.class);

    /** 每轮最多处理的租户数保护（异常数据防御）。 */
    private static final int MAX_TENANTS_PER_ROUND = 10_000;

    private final PipelineRunRepository runRepository;

    private final CiRunLogRepository runLogRepository;

    private final PipelineRevisionRepository revisionRepository;

    private final CiSettings settings;

    /**
     * 构造。
     *
     * @param runRepository      运行仓储（租户清单 + 删除）
     * @param runLogRepository   日志仓储
     * @param revisionRepository 修订仓储
     * @param settings           配置读取（租户级保留期）
     */
    public CiHousekeepingTask(
            PipelineRunRepository runRepository,
            CiRunLogRepository runLogRepository,
            PipelineRevisionRepository revisionRepository,
            CiSettings settings) {
        this.runRepository = runRepository;
        this.runLogRepository = runLogRepository;
        this.revisionRepository = revisionRepository;
        this.settings = settings;
    }

    /**
     * 跑一轮清理（**每天一次**；首次延迟 180 秒——排在迁移/权限注册之后）。
     *
     * <p>⚠️ {@code fixedDelay}（上一轮结束后再计时）——删除是写操作，两轮重叠没有意义。
     */
    @Scheduled(
            scheduler = CiSchedulerConfiguration.HOUSEKEEPING_SCHEDULER,
            fixedDelayString = "${nexora.cicd.housekeeping.interval-seconds:86400}000",
            initialDelayString = "180000")
    public void purgeExpired() {
        // ⚠️ 一轮共用一个 now：所有租户的 cutoff 由同一个时刻算出
        Instant now = Instant.now();
        List<Long> tenantIds = runRepository.findDistinctTenantIds();
        if (tenantIds.size() > MAX_TENANTS_PER_ROUND) {
            log.warn("CI 清理：租户数 {} 超过单轮保护上限 {}，本轮只处理前 {} 个",
                    tenantIds.size(), MAX_TENANTS_PER_ROUND, MAX_TENANTS_PER_ROUND);
            tenantIds = tenantIds.subList(0, MAX_TENANTS_PER_ROUND);
        }
        int deletedRuns = 0;
        int deletedLogs = 0;
        int deletedRevisions = 0;
        for (Long tenantId : tenantIds) {
            // ⚠️ 逐租户独立容错：只捕可预期的两类（领域拒绝 / 连接抖动）；
            //    未预期的异常不吞（照 M10/M13/M17 逐字同款）。
            try {
                int retentionDays = settings.runRetentionDays(tenantId);
                Instant cutoff = now.minus(retentionDays, ChronoUnit.DAYS);
                // 先子后父：日志 → run → 旧修订
                deletedLogs += runLogRepository.deleteCreatedBefore(tenantId, cutoff);
                deletedRuns += runRepository.deleteCreatedBefore(tenantId, cutoff);
                deletedRevisions += revisionRepository.deleteCreatedBefore(tenantId, cutoff);
            } catch (NexoraException | DataAccessException expected) {
                log.warn("CI 清理失败（租户 {}）——本轮跳过该租户，下轮重试：{}",
                        tenantId, expected.getMessage(), expected);
            }
        }
        if (deletedRuns + deletedLogs + deletedRevisions > 0) {
            log.info("CI 清理完成：run {} 条 / 日志段 {} 条 / 修订 {} 条",
                    deletedRuns, deletedLogs, deletedRevisions);
        }
    }
}
