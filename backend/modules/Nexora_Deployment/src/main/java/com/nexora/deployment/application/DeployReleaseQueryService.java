package com.nexora.deployment.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.PageResult;
import com.nexora.deployment.domain.DeployErrorCode;
import com.nexora.deployment.domain.model.DeploymentRelease;
import com.nexora.deployment.domain.model.ReleaseStatus;
import com.nexora.deployment.domain.repository.DeploymentReleaseRepository;
import com.nexora.deployment.domain.repository.DeploymentStepRepository;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 发布查询（{@code 04} §2.3 端点 9 / 11 / 12）。
 *
 * <p>⚠️ 部署历史按 <strong>`id` 升序</strong>，不按 stage 分组 ——
 * 健康检查重试会产生多条 `HEALTH_CHECK`（{@code 04} §3.4）。
 */
@Component("deployReleaseQueryService")
public class DeployReleaseQueryService {

    private final DeploymentReleaseRepository releaseRepository;

    private final DeploymentStepRepository stepRepository;

    /**
     * 构造。
     *
     * @param releaseRepository 发布仓储
     * @param stepRepository    部署历史仓储
     */
    public DeployReleaseQueryService(
            DeploymentReleaseRepository releaseRepository, DeploymentStepRepository stepRepository) {
        this.releaseRepository = releaseRepository;
        this.stepRepository = stepRepository;
    }

    /**
     * 分页查（租户 + `created_at DESC`）。
     *
     * @param tenantId      租户
     * @param targetId      目标（可空）
     * @param environmentId 环境（可空）
     * @param status        状态过滤（可空 —— 非法值 400）
     * @param page          页码（从 1 开始）
     * @param pageSize      每页条数
     * @return 分页结果
     */
    @Transactional(readOnly = true)
    public PageResult<ReleaseView> page(
            long tenantId,
            Long targetId,
            Long environmentId,
            String status,
            int page,
            int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, pageSize);
        ReleaseStatus filter = ReleaseStatus.parseOrNull(status);
        long total = releaseRepository.count(tenantId, targetId, environmentId, filter);
        List<ReleaseView> records = releaseRepository
                .findPage(tenantId, targetId, environmentId, filter, (safePage - 1) * safeSize, safeSize)
                .stream()
                .map(ReleaseView::of)
                .toList();
        return PageResult.of(records, safePage, safeSize, total);
    }

    /**
     * 详情。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 视图
     * @throws NexoraException 不存在 / 跨租户（404）
     */
    @Transactional(readOnly = true)
    public ReleaseView detail(long tenantId, long id) {
        return ReleaseView.of(requireExisting(tenantId, id));
    }

    /**
     * 部署历史。
     *
     * @param tenantId  租户
     * @param releaseId 发布
     * @return 时间线（按 `id` 升序）
     * @throws NexoraException 发布不存在（404 —— 先验存在，避免「空列表」被误读成「没执行」）
     */
    @Transactional(readOnly = true)
    public List<StepView> steps(long tenantId, long releaseId) {
        requireExisting(tenantId, releaseId);
        return stepRepository.findByRelease(tenantId, releaseId).stream()
                .map(StepView::of)
                .toList();
    }

    /**
     * 取发布或 404。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     * @throws NexoraException 不存在 / 跨租户（404 —— **刻意不区分**）
     */
    @Transactional(readOnly = true)
    public DeploymentRelease requireExisting(long tenantId, long id) {
        return releaseRepository
                .findById(tenantId, id)
                .orElseThrow(() -> new NexoraException(
                        DeployErrorCode.DEPLOY_RELEASE_NOT_FOUND, "发布单不存在"));
    }
}
