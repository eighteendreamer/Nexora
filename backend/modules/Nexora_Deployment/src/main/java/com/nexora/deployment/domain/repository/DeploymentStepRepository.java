package com.nexora.deployment.domain.repository;

import com.nexora.deployment.domain.model.DeploymentStep;
import java.util.List;

/**
 * 部署历史仓储（{@code devops.deployment_step}）。
 *
 * <h2>⚠️⚠️ append-only：接口上<strong>没有</strong> `update` / `delete`</h2>
 * <p>这不是自觉，是<strong>形状保证</strong>：{@code 09} 有一条守卫断言本接口
 * 不存在 `update` / `updateWithVersion` / `delete` / `deleteById` / `save` / `remove`
 * （照 M14 的 {@code PipelineRevisionRepository} / {@code CiRunLogRepository}）。
 * 「部署历史」一旦可改，它就不再是审计材料。
 *
 * <p>⚠️ 与 M14 的保留期删除<strong>刻意不同</strong>：部署历史<strong>没有</strong>
 * 保留期（{@code 00} §五 #3 —— 它是变更审计材料，删掉就无法回答「上个月那次发布做了什么」）。
 */
public interface DeploymentStepRepository {

    /**
     * 追加一条。
     *
     * @param step 记录（`id` 空）
     * @return 带数据库生成标识的记录
     */
    DeploymentStep insert(DeploymentStep step);

    /**
     * 某发布的全部阶段记录。
     *
     * <p>⚠️ 按 <strong>`id` 升序</strong>，不按 stage 分组 ——
     * 健康检查重试会产生多条 `HEALTH_CHECK`（{@code 04} §3.4）。
     *
     * @param tenantId  租户
     * @param releaseId 发布
     * @return 时间线
     */
    List<DeploymentStep> findByRelease(long tenantId, long releaseId);
}
