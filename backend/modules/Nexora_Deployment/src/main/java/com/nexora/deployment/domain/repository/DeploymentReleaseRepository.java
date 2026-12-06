package com.nexora.deployment.domain.repository;

import com.nexora.deployment.domain.model.DeploymentRelease;
import com.nexora.deployment.domain.model.ReleaseStatus;
import java.util.List;
import java.util.Optional;

/**
 * 发布单仓储（{@code devops.deployment_release}）。
 *
 * <h2>⚠️⚠️ 状态迁移是 {@link #transition}（条件更新），不是 `update`</h2>
 * <p>{@code WHERE status = <期望值>}：影响 0 行 = 被别人抢先 → 调用方**跳过，不是报错**
 * （{@code MEMORY.md} 4.15）。这与环境 / 目标的乐观锁是两回事 ——
 * 那两个是「编辑冲突」（要用户刷新重试），这里是「状态竞争」（重试没意义）。
 */
public interface DeploymentReleaseRepository {

    /**
     * 插入。
     *
     * @param release 聚合（`id` 空）
     * @return 带数据库生成标识的聚合
     * @throws com.nexora.core.common.exception.NexoraException
     *     同目标已有活跃发布（409 {@code DEPLOY_RELEASE_ALREADY_ACTIVE}）
     */
    DeploymentRelease insert(DeploymentRelease release);

    /**
     * 按标识查（租户内）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     */
    Optional<DeploymentRelease> findById(long tenantId, long id);

    /**
     * 分页查（租户 + `created_at DESC`）。
     *
     * @param tenantId      租户
     * @param targetId      目标（{@code null} = 全部）
     * @param environmentId 环境（{@code null} = 全部）
     * @param status        状态（{@code null} = 全部）
     * @param offset        偏移
     * @param limit         条数
     * @return 发布列表
     */
    List<DeploymentRelease> findPage(
            long tenantId,
            Long targetId,
            Long environmentId,
            ReleaseStatus status,
            int offset,
            int limit);

    /**
     * 计数。
     *
     * @param tenantId      租户
     * @param targetId      目标（可空）
     * @param environmentId 环境（可空）
     * @param status        状态（可空）
     * @return 总数
     */
    long count(
            long tenantId, Long targetId, Long environmentId, ReleaseStatus status);

    /**
     * 某目标的活跃发布（并发闸门的读侧 —— 用于把「已有哪条在跑」写进 409 的 message）。
     *
     * @param tenantId 租户
     * @param targetId 目标
     * @return 活跃发布
     */
    Optional<DeploymentRelease> findActiveByTarget(long tenantId, long targetId);

    /**
     * 某目标**最近一次成功**的发布（`NX_ROLLBACK_TO` 的取值来源 —— {@code 04} §3.5）。
     *
     * @param tenantId 租户
     * @param targetId 目标
     * @return 最近成功的发布
     */
    Optional<DeploymentRelease> findLastSucceeded(long tenantId, long targetId);

    /**
     * 查找某次发布之前的最近一次成功发布（手动回滚时排除被回滚的当前版本，避免回滚成自己）。
     *
     * @param tenantId         租户
     * @param targetId         目标
     * @param beforeReleaseId  被回滚的发布标识（可空）
     * @return 之前的最近成功发布
     */
    default Optional<DeploymentRelease> findPreviousSucceeded(
            long tenantId, long targetId, Long beforeReleaseId) {
        return findLastSucceeded(tenantId, targetId);
    }

    /**
     * 启动恢复：将进程重启遗留的 {@code RUNNING} 僵尸发布收敛为 {@code FAILED}，释放活跃唯一索引。
     *
     * @param now 恢复时刻
     * @return 受影响行数
     */
    default int failOrphanedRunning(java.time.Instant now) {
        return 0;
    }

    /**
     * ⚠️ 条件更新（状态迁移的**唯一**写路径）。
     *
     * @param release        新状态下的聚合（{@code id} 必填）
     * @param expectedStatus 期望的当前状态（`WHERE status = ?`）
     * @return {@code true} 表示迁移成功；{@code false} = 被别人抢先（**跳过，不报错**）
     */
    boolean transition(DeploymentRelease release, ReleaseStatus expectedStatus);
}
