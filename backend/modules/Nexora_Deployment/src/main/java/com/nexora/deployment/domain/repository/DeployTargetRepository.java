package com.nexora.deployment.domain.repository;

import com.nexora.deployment.domain.model.DeployTarget;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 部署目标仓储（{@code devops.deployment_target}）。
 *
 * <p>⚠️ 所有读都带 `deleted_at IS NULL`（软删的目标对用户不存在）——
 * 但发布历史里存了 `target_name_snapshot`，所以历史仍然可读（{@code 02} §3.3）。
 */
public interface DeployTargetRepository {

    /**
     * 插入。
     *
     * @param target 聚合（`id` 空）
     * @return 带数据库生成标识的聚合
     * @throws com.nexora.core.common.exception.NexoraException 同环境内重名（409）
     */
    DeployTarget insert(DeployTarget target);

    /**
     * 按标识查（租户内、未软删）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     */
    Optional<DeployTarget> findById(long tenantId, long id);

    /**
     * 分页查。
     *
     * @param tenantId      租户
     * @param environmentId 环境（{@code null} = 全部）
     * @param offset        偏移
     * @param limit         条数
     * @return 按标识升序
     */
    List<DeployTarget> findPage(long tenantId, Long environmentId, int offset, int limit);

    /**
     * 计数。
     *
     * @param tenantId      租户
     * @param environmentId 环境（{@code null} = 全部）
     * @return 总数
     */
    long count(long tenantId, Long environmentId);

    /**
     * 某环境下的目标数（环境列表的 `targetCount` 用）。
     *
     * @param tenantId      租户
     * @param environmentId 环境
     * @return 数量
     */
    long countByEnvironment(long tenantId, long environmentId);

    /**
     * 乐观锁更新。
     *
     * @param target 聚合（`version` = 期望旧版本）
     * @return 更新后的聚合；版本不匹配 / 不存在 → 空
     */
    Optional<DeployTarget> updateWithVersion(DeployTarget target);

    /**
     * 软删（乐观锁）。
     *
     * @param tenantId        租户
     * @param id              标识
     * @param expectedVersion 期望版本
     * @param at              时间
     * @return {@code true} 表示删成功
     */
    boolean softDelete(long tenantId, long id, long expectedVersion, Instant at);
}
