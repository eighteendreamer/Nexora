package com.nexora.deployment.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.deployment.domain.DeployErrorCode;
import com.nexora.deployment.domain.model.DeploymentRelease;
import com.nexora.deployment.domain.model.ReleaseStatus;
import com.nexora.deployment.domain.repository.DeploymentReleaseRepository;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 发布的审批类动作（{@code 04} §2.3 端点 13 / 14 / 15）。
 *
 * <h2>⚠️ 三个动作的幂等性<strong>刻意不同</strong></h2>
 * <ul>
 *   <li>{@code approve} —— <strong>不幂等</strong>（第二次 → 409）：「谁批的」是事实，
 *       重复批准会让审计里出现两条批准记录；</li>
 *   <li>{@code reject} —— 同「不幂等」（第二次状态已不是 `PENDING_APPROVAL`）；</li>
 *   <li>{@code cancel} —— <strong>幂等</strong>（对已 `CANCELLED` 再取消 → 200 无操作）：
 *       取消的目标态是唯一的，重复请求不改变任何事实。</li>
 * </ul>
 *
 * <h2>⚠️ 拒绝<strong>不要 428</strong></h2>
 * <p>「不做」是安全方向 —— 二次确认的意义是「防止误触发危险动作」（{@code 04} 端点 14 的注）。
 */
@Component("deployReleaseCommandService")
public class DeployReleaseCommandService {

    private final DeploymentReleaseRepository releaseRepository;

    private final DeployReleaseQueryService releaseQueryService;

    private final DeployWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param releaseRepository   发布仓储
     * @param releaseQueryService 发布查询（404 语义）
     * @param writeSupport        写支持（审计）
     */
    public DeployReleaseCommandService(
            DeploymentReleaseRepository releaseRepository,
            DeployReleaseQueryService releaseQueryService,
            DeployWriteSupport writeSupport) {
        this.releaseRepository = releaseRepository;
        this.releaseQueryService = releaseQueryService;
        this.writeSupport = writeSupport;
    }

    /**
     * 审批通过（`PENDING_APPROVAL → APPROVED`）。
     *
     * @param tenantId  租户
     * @param releaseId 发布
     * @param confirmed 二次确认（审批是「放行一次生产变更」—— 高危）
     * @param operator  审批人
     * @param now       时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 不存在（404）/ 状态不对（409）/ 自批（409）
     */
    @Transactional
    public ReleaseView approve(
            long tenantId, long releaseId, Boolean confirmed, String operator, Instant now) {
        CommandSupport.requireConfirmed(confirmed, "审批部署发布");
        DeploymentRelease release = releaseQueryService.requireExisting(tenantId, releaseId);
        DeploymentRelease approved = release.approve(operator, now);
        if (!releaseRepository.transition(approved, ReleaseStatus.PENDING_APPROVAL)) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_RELEASE_STATE_INVALID,
                    "这条发布的状态已变化（可能已被他人处理）—— 请刷新后查看");
        }
        writeSupport.audit(
                releaseId,
                DeployWriteSupport.ACTION_RELEASE_APPROVE,
                true,
                "审批通过发布 #" + releaseId + "（" + release.targetNameSnapshot() + " / "
                        + release.versionLabel().value() + "）");
        return ReleaseView.of(approved);
    }

    /**
     * 拒绝（`PENDING_APPROVAL → REJECTED`，理由必填）。
     *
     * @param tenantId  租户
     * @param releaseId 发布
     * @param reason    理由（必填）
     * @param operator  审批人
     * @param now       时间
     * @return 视图
     * @throws NexoraException 不存在（404）/ 状态不对（409）/ 自批（409）/ 理由空（400）
     */
    @Transactional
    public ReleaseView reject(
            long tenantId, long releaseId, String reason, String operator, Instant now) {
        DeploymentRelease release = releaseQueryService.requireExisting(tenantId, releaseId);
        DeploymentRelease rejected = release.reject(operator, reason, now);
        if (!releaseRepository.transition(rejected, ReleaseStatus.PENDING_APPROVAL)) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_RELEASE_STATE_INVALID,
                    "这条发布的状态已变化（可能已被他人处理）—— 请刷新后查看");
        }
        writeSupport.audit(
                releaseId,
                DeployWriteSupport.ACTION_RELEASE_REJECT,
                true,
                "拒绝发布 #" + releaseId + "（理由：" + rejected.rejectReason() + "）");
        return ReleaseView.of(rejected);
    }

    /**
     * 取消（`PENDING_APPROVAL` / `APPROVED → CANCELLED` —— **幂等**）。
     *
     * <p>⚠️⚠️ `RUNNING` 上取消 → <strong>409</strong>：执行到一半取消会留下
     * 「目标机上不知道是哪个版本」的半成品状态，比让它跑完再回滚<strong>更危险</strong>。
     *
     * @param tenantId  租户
     * @param releaseId 发布
     * @param operator  操作人
     * @param now       时间
     * @return 视图
     * @throws NexoraException 不存在（404）/ `RUNNING` 或终态（409）
     */
    @Transactional
    public ReleaseView cancel(long tenantId, long releaseId, String operator, Instant now) {
        DeploymentRelease release = releaseQueryService.requireExisting(tenantId, releaseId);
        if (release.status() == ReleaseStatus.CANCELLED) {
            // ⚠️ 幂等 no-op（04 §一 逐字）
            return ReleaseView.of(release);
        }
        DeploymentRelease cancelled = release.cancel(operator, now);
        if (!releaseRepository.transition(cancelled, release.status())) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_RELEASE_STATE_INVALID,
                    "这条发布的状态已变化（可能已开始执行）—— 请刷新后查看");
        }
        writeSupport.audit(
                releaseId,
                DeployWriteSupport.ACTION_RELEASE_CANCEL,
                false,
                "取消发布 #" + releaseId + "（原状态 " + release.status() + "）");
        return ReleaseView.of(cancelled);
    }
}
