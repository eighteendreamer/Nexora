package com.nexora.deployment.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.deployment.domain.DeployErrorCode;
import com.nexora.deployment.domain.model.DeployEnvironment;
import com.nexora.deployment.domain.repository.DeployEnvironmentRepository;
import com.nexora.deployment.domain.repository.DeployTargetRepository;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 环境查询（{@code 04} §2.1 端点 1）。
 *
 * <p>⚠️ <strong>不分页</strong>：环境是个位数（{@code 04} §一 的例外，与 {@code /ci/runners} 同款）。
 * 分页会让「环境下拉框」需要先请求一次才知道总数 —— 而它本来就要全量。
 */
@Component("deployEnvironmentQueryService")
public class EnvironmentQueryService {

    private final DeployEnvironmentRepository environmentRepository;

    private final DeployTargetRepository targetRepository;

    /**
     * 构造。
     *
     * @param environmentRepository 环境仓储
     * @param targetRepository      目标仓储（`targetCount` 的来源）
     */
    public EnvironmentQueryService(
            DeployEnvironmentRepository environmentRepository,
            DeployTargetRepository targetRepository) {
        this.environmentRepository = environmentRepository;
        this.targetRepository = targetRepository;
    }

    /**
     * 全部环境（按名称排序，含目标数）。
     *
     * @param tenantId 租户
     * @return 环境列表
     */
    @Transactional(readOnly = true)
    public List<EnvironmentView> list(long tenantId) {
        return environmentRepository.findAll(tenantId).stream()
                .map(environment -> EnvironmentView.of(
                        environment,
                        targetRepository.countByEnvironment(tenantId, environment.id())))
                .toList();
    }

    /**
     * 取环境或 404。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     * @throws NexoraException 不存在 / 跨租户（404 —— **刻意不区分**）
     */
    @Transactional(readOnly = true)
    public DeployEnvironment requireExisting(long tenantId, long id) {
        return environmentRepository
                .findById(tenantId, id)
                .orElseThrow(() -> new NexoraException(
                        DeployErrorCode.DEPLOY_ENVIRONMENT_NOT_FOUND, "部署环境不存在"));
    }

    /**
     * 取环境名（目标视图装配用 —— 找不到时回落到 `#id`）。
     *
     * <p>⚠️ 回落而不是抛错：目标列表里的环境名是<strong>展示信息</strong>，
     * 一个查不到名字的环境不该让整页 500（而 FK 保证它其实不会发生）。
     *
     * @param tenantId 租户
     * @param id       环境标识
     * @return 名称
     */
    public String nameOf(long tenantId, long id) {
        return environmentRepository
                .findById(tenantId, id)
                .map(environment -> environment.name().value())
                .orElse("#" + id);
    }
}
