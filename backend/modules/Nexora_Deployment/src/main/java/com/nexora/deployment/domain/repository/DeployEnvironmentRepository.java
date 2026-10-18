package com.nexora.deployment.domain.repository;

import com.nexora.deployment.domain.model.DeployEnvironment;
import java.util.List;
import java.util.Optional;

/**
 * 环境仓储（{@code devops.deployment_environment}）。
 *
 * <p>⚠️ <strong>没有 `delete`</strong>：环境不可删（{@code 02} §2.3 ——
 * 有历史发布引用，且「停用环境」会让「这条发布为什么不能再发」变得含糊）。
 */
public interface DeployEnvironmentRepository {

    /**
     * 插入。
     *
     * @param environment 聚合（`id` 空）
     * @return 带数据库生成标识的聚合
     * @throws com.nexora.core.common.exception.NexoraException 重名（409）
     */
    DeployEnvironment insert(DeployEnvironment environment);

    /**
     * 按标识查（租户内）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合（不存在 / 跨租户 → 空）
     */
    Optional<DeployEnvironment> findById(long tenantId, long id);

    /**
     * 按名称查（租户内 —— 重名判定的读侧）。
     *
     * @param tenantId 租户
     * @param name     名称
     * @return 聚合
     */
    Optional<DeployEnvironment> findByName(long tenantId, String name);

    /**
     * 全部环境（**不分页** —— 个位数，{@code 04} §一 的例外）。
     *
     * @param tenantId 租户
     * @return 按名称排序
     */
    List<DeployEnvironment> findAll(long tenantId);

    /**
     * 乐观锁更新。
     *
     * @param environment 聚合（`version` = 期望旧版本）
     * @return 更新后的聚合；版本不匹配 / 不存在 → 空
     */
    Optional<DeployEnvironment> updateWithVersion(DeployEnvironment environment);
}
