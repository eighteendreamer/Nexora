package com.nexora.artifact.domain.repository;

import com.nexora.artifact.domain.model.Artifact;
import com.nexora.artifact.domain.model.ArtifactKind;
import com.nexora.artifact.domain.model.ArtifactStatus;
import com.nexora.core.common.pagination.PageSlice;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 制品仓储（{@code devops.artifact}）。
 *
 * <h2>⚠️ 没有 {@code update}</h2>
 * <p>制品登记后<b>不可改</b>（{@code 01} D205）—— 要改内容就发新版本。
 * 唯一会变的是 {@code status}，且只能通过 {@link #markDeleted} 的
 * <b>条件更新</b>（{@code WHERE status = 'AVAILABLE'}），不是乐观锁
 * （本表没有 {@code version} 列 —— {@code 02} §3.1）。
 *
 * <h2>⚠️⚠️ 过期是<b>派生值</b>，所以查询要带「过期窗口」</h2>
 * <p>过期 = {@code created_at + repository.retention_days < now}。
 * 保留期在<b>另一张表</b>，本层拿不到 → 由调用方算好每个仓库的截止时刻传进来
 * （{@link ExpiryWindow}）。这比在 SQL 里 JOIN 再算更笨，但**只有一处口径**
 * （与 {@code ArtifactRepository.expiresAtFor} 逐字一致）。
 *
 * @see ExpiryWindow
 */
public interface ArtifactStore {

    /**
     * 插入。
     *
     * @param artifact 聚合（{@code id} 空、{@code status} = AVAILABLE）
     * @return 带数据库生成标识的聚合
     * @throws com.nexora.core.common.exception.NexoraException 同仓库同版本已存在（409）
     */
    Artifact insert(Artifact artifact);

    /**
     * 按标识查<b>未删除</b>的制品。
     *
     * <p>⚠️ 已软删 / 跨租户 / 不存在一律返回空 —— 调用方统一翻 404
     * （{@code MEMORY.md} 4.9：跨租户「不存在」一律 404）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     */
    Optional<Artifact> findActiveById(long tenantId, long id);

    /**
     * 分页检索（列表页）。
     *
     * @param tenantId 租户
     * @param filter   过滤条件
     * @param windows  过期窗口（<b>必须覆盖该租户的全部仓库</b> —— 否则
     *                 {@code expired} 过滤会漏掉「没有窗口」的仓库）
     * @param offset   偏移
     * @param limit    条数
     * @return 一页（按 {@code created_at DESC}）
     */
    PageSlice<Artifact> search(
            long tenantId, ArtifactFilter filter, List<ExpiryWindow> windows, int offset, int limit);

    /**
     * 某仓库的<b>在用</b>制品数（仓库列表页的 {@code artifactCount}）。
     *
     * <p>⚠️ 刻意<b>不做</b>「一次查出所有仓库的计数」（`GROUP BY`）：仓库是个位数
     * （{@code 04} §一），逐仓库计数让映射代码只处理一个标量，
     * 而不是多一张「计数行」DTO —— 后者是一处**没有第二个消费方**的映射。
     *
     * @param tenantId     租户
     * @param repositoryId 仓库
     * @return 条数（`status = AVAILABLE`）
     */
    long countActive(long tenantId, long repositoryId);

    /**
     * 某仓库已过期的在用制品数（仓库列表页的 {@code expiredCount}）。
     *
     * @param tenantId       租户
     * @param repositoryId   仓库
     * @param expiredBefore  截止时刻（{@code created_at < 它} 即为过期）；
     *                       {@code null} = 该仓库永久保留 → 恒为 0
     * @return 条数
     */
    long countExpired(long tenantId, long repositoryId, Instant expiredBefore);

    /**
     * 取一批「可清理」的制品（{@code purge} 的候选）。
     *
     * @param tenantId     租户
     * @param repositoryId 仓库（{@code null} = 全部仓库）
     * @param windows      过期窗口
     * @param limit        本次最多取多少条（⚠️ 一次不删光 —— 让失败可重试）
     * @return 候选（按 {@code created_at ASC}，最老的先清）
     */
    List<Artifact> findExpired(
            long tenantId, Long repositoryId, List<ExpiryWindow> windows, int limit);

    /**
     * 软删（条件更新：只有 {@code AVAILABLE} 会被改）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param now      时间
     * @return {@code true} 表示本次真的改了 1 行；{@code false} = 已被别人删掉 / 不存在
     */
    boolean markDeleted(long tenantId, long id, Instant now);

    /**
     * 某个仓库的「过期截止时刻」（{@code created_at < cutoff} 即过期）。
     *
     * @param repositoryId 仓库
     * @param cutoff       截止时刻；{@code null} = 永久保留（永不过期）
     */
    record ExpiryWindow(long repositoryId, Instant cutoff) {
    }

    /**
     * 列表过滤条件（全部可空 = 不过滤）。
     *
     * @param repositoryId 仓库
     * @param kind         类型
     * @param status       状态（⚠️ 只有 {@code AVAILABLE} / {@code DELETED} ——
     *                     没有 {@code EXPIRED}，那是派生值）
     * @param expired      是否过期（{@code null} = 不管）
     * @param sourceRunId  来源构建
     * @param keyword      版本号模糊匹配（⚠️ 不搜 {@code storageKey} ——
     *                     键里有租户前缀，搜它等于泄漏别人的键形状）
     */
    record ArtifactFilter(
            Long repositoryId,
            ArtifactKind kind,
            ArtifactStatus status,
            Boolean expired,
            Long sourceRunId,
            String keyword) {
    }
}
