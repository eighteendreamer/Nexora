package com.nexora.cicd.domain.repository;

import com.nexora.cicd.domain.model.PipelineRun;
import com.nexora.cicd.domain.model.RunStatus;
import com.nexora.cicd.domain.model.TriggerKind;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 运行仓储（{@code 02-domain-model.md} §4；{@code 03} 表六 —— 不软删）。
 *
 * <h2>⚠️ 三条专用方法（对应三条设计决定）</h2>
 * <ul>
 *   <li>{@link #insert}：**并发闸门**（{@code uk_ci_run_active} 部分唯一索引）——
 *       实现层把唯一冲突翻译成 {@code CI_RUN_ALREADY_RUNNING}（**带在跑 run 的 id**）；</li>
 *   <li>{@link #markRunningIfPending}：**条件更新**（{@code WHERE status='PENDING'}）——
 *       「取消与启动同时发生」时**恰好一方成功**（影响 0 行 = 竞态输了，不是报错）；</li>
 *   <li>{@link #markCancelRequested}：**定向 update**（只改一个布尔列）——
 *       用户线程与执行线程并发写 run 行时不互相覆盖（执行线程的整行更新看不到
 *       用户刚置的取消位——所以 PENDING/RUNNING 的条件在 SQL 里，取消位的读取
 *       由执行线程**每步重新查询**）。</li>
 * </ul>
 */
public interface PipelineRunRepository {

    /**
     * 插入并返回带主键的对象；**活跃 run 冲突 → {@code CI_RUN_ALREADY_RUNNING}**。
     *
     * @param run 新运行（PENDING）
     * @return 落库后的运行
     */
    PipelineRun insert(PipelineRun run);

    /**
     * 按主键查询（租户内）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 运行
     */
    Optional<PipelineRun> findById(long tenantId, long id);

    /**
     * 分页（租户内、created_at 倒序；三个筛选均可空）。
     *
     * @param tenantId     租户
     * @param pipelineId   筛选（可空）
     * @param status       筛选（可空）
     * @param triggerKind  筛选（可空）
     * @param offset       偏移
     * @param limit        条数
     * @return 列表
     */
    List<PipelineRun> findPage(
            long tenantId, Long pipelineId, RunStatus status, TriggerKind triggerKind,
            int offset, int limit);

    /**
     * 计数（同 {@link #findPage} 的筛选口径）。
     *
     * @param tenantId    租户
     * @param pipelineId  筛选（可空）
     * @param status      筛选（可空）
     * @param triggerKind 筛选（可空）
     * @return 总数
     */
    long count(long tenantId, Long pipelineId, RunStatus status, TriggerKind triggerKind);

    /**
     * 流水线**最近一次** run（列表页的 {@code lastRun} 子对象——按 created_at 倒序取 1）。
     *
     * <p>⚠️ 走 {@code idx_ci_run_pipeline_recent}（{@code V1401}——pipeline_id + created_at DESC）；
     * 列表页的 N ≤ 每页条数，每次是索引点查。
     *
     * @param tenantId   租户
     * @param pipelineId 流水线
     * @return 最近一次运行
     */
    Optional<PipelineRun> findLatestByPipeline(long tenantId, long pipelineId);

    /**
     * 该租户**活跃** run 的个数（PENDING / RUNNING）—— 租户级并发帽的读侧
     * （{@code O-54} 接线，2026-10-20）。
     *
     * <p>⚠️ 与 {@code uk_ci_run_active}（同一 pipeline 至多 1 个活跃 run）**不是一回事**：
     * 那个是**正确性防线**（fail-safe），这个是**资源帽**（防止一个租户把执行线程吃光）。
     *
     * @param tenantId 租户
     * @return 活跃 run 数
     */
    long countActiveByTenant(long tenantId);

    /**
     * 流水线的**活跃** run（并发闸门的诊断与重试前的检查用）。
     *
     * @param pipelineId 流水线
     * @return 活跃运行（PENDING / RUNNING）
     */
    Optional<PipelineRun> findActiveByPipeline(long pipelineId);

    /**
     * 启动（条件：{@code status='PENDING'} 且租户匹配）。
     *
     * @param tenantId 租户
     * @param runId    运行
     * @param now      时间
     * @return 是否命中（{@code false} = 已被取消或被抢先）
     */
    boolean markRunningIfPending(long tenantId, long runId, Instant now);

    /**
     * 置取消位（条件：{@code status IN ('PENDING','RUNNING')}——终态不命中）。
     *
     * @param tenantId 租户
     * @param runId    运行
     * @return 是否命中
     */
    boolean markCancelRequested(long tenantId, long runId);

    /**
     * 终态落库（全状态写：status / finishedAt / failedStepName / updatedAt）。
     * ⚠️ 由**唯一执行线程**调用（单写者——不需要乐观锁）。
     *
     * @param run 运行聚合
     * @return 是否命中
     */
    boolean updateState(PipelineRun run);

    /**
     * 保留期清理（**epoch 算术判界**——逐租户各自的 cutoff，{@code 01} D109）。
     *
     * @param tenantId 租户
     * @param cutoff   截止时间
     * @return 删除条数
     */
    long deleteCreatedBefore(long tenantId, Instant cutoff);

    /**
     * 出现过 run 的租户清单（去重——清理任务的遍历入口，照 M17 的
     * {@code findDistinctTenantIds} 先例）。
     *
     * @return 租户标识列表
     */
    List<Long> findDistinctTenantIds();

    /**
     * 启动恢复：将进程重启遗留的 {@code PENDING / RUNNING} 僵尸运行收敛为 {@code FAILED}，
     * 释放 {@code uk_ci_run_active} 并发闸门。
     *
     * @param now 恢复时刻
     * @return 受影响行数
     */
    default int failOrphanedActive(Instant now) {
        return 0;
    }
}
