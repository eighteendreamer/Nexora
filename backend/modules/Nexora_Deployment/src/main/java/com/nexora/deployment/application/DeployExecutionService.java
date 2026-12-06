package com.nexora.deployment.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.deployment.adapter.output.alert.DeployNotificationAdapter;
import com.nexora.deployment.domain.model.DeployStage;
import com.nexora.deployment.domain.model.DeployTarget;
import com.nexora.deployment.domain.model.DeploymentRelease;
import com.nexora.deployment.domain.model.ReleaseKind;
import com.nexora.deployment.domain.model.ReleaseStatus;
import com.nexora.deployment.domain.repository.DeployTargetRepository;
import com.nexora.deployment.domain.repository.DeploymentReleaseRepository;
import com.nexora.deployment.domain.service.DeployScriptBuilder;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 发布**执行链**（{@code 01} D209 —— 五段怎么跑、失败怎么办）。
 *
 * <h2>⚠️ 为什么从 {@link DeployOrchestrationService} 拆出来</h2>
 * <p>「编排」（发起 / 开始 / 回滚 + 执行前的拒绝）与「执行」（五段 + 自动回滚 + 通知）
 * 是两件事，塞在一个类里超过 500 行（{@code config/checkstyle} 的 {@code FileLength}
 * 是硬门禁）。拆分的边界按<strong>事务与线程</strong>划：
 * <ul>
 *   <li>{@code DeployOrchestrationService} 里的方法都是 {@code @Transactional}
 *       （请求线程）；</li>
 *   <li>本类的方法**不在事务里**（执行线程 —— 每一步各自提交，因为一次发布可能跑几分钟，
 *       不能占一个长事务）。</li>
 * </ul>
 *
 * <h2>⚠️⚠️ 阶段计划（五段里实际会跑的那几段）</h2>
 * <p>`PRE_CHECK` → `BACKUP` → <strong>主段</strong> → `HEALTH_CHECK`；
 * 主段由 {@link ReleaseKind#mainStage()} 决定（普通发布跑 `DEPLOY`，回滚类跑 `ROLLBACK`）。
 * 未配置的段记一条 `SKIPPED`（⚠️ **`HEALTH_CHECK` 例外**：整段没配就什么都不记，
 * 因为「没配健康检查」不是「跳过了一段」）。
 *
 * <h2>⚠️ 失败时的自动回滚（三条同时成立才做）</h2>
 * <p>① 本次是普通部署（回滚类失败不能再递归回滚）；② 失败段<strong>已经可能改变过目标机</strong>
 * （`PRE_CHECK` / `BACKUP` 不算）；③ 目标配了 `rollbackCommand`。
 * 回滚成功 → `ROLLED_BACK`（`failedStage` 仍记<strong>失败的那一段</strong>）；否则 `FAILED`。
 */
@Component("deployExecutionService")
public class DeployExecutionService {

    private static final Logger log = LoggerFactory.getLogger(DeployExecutionService.class);

    /** 部署命令的单段超时（秒 —— 与 {@link DeployStageRunner} 一致）。 */
    private static final int DEPLOY_COMMAND_TIMEOUT_SECONDS = 600;

    private final DeploymentReleaseRepository releaseRepository;

    private final DeployTargetRepository targetRepository;

    private final DeployStageRunner stageRunner;

    private final DeployNotificationAdapter notificationAdapter;

    /**
     * 构造。
     *
     * @param releaseRepository   发布仓储
     * @param targetRepository    目标仓储
     * @param stageRunner         单阶段执行器
     * @param notificationAdapter 通知适配器（仅失败 / 已回滚）
     */
    public DeployExecutionService(
            DeploymentReleaseRepository releaseRepository,
            DeployTargetRepository targetRepository,
            DeployStageRunner stageRunner,
            DeployNotificationAdapter notificationAdapter) {
        this.releaseRepository = releaseRepository;
        this.targetRepository = targetRepository;
        this.stageRunner = stageRunner;
        this.notificationAdapter = notificationAdapter;
    }

    /**
     * 执行一条发布（在专用线程里跑 —— **不在事务里**）。
     *
     * @param tenantId  租户
     * @param releaseId 发布
     */
    public void execute(long tenantId, long releaseId) {
        AtomicReference<DeployStage> currentStage = new AtomicReference<>();
        boolean finished = false;
        try {
            DeploymentRelease release = releaseRepository.findById(tenantId, releaseId).orElse(null);
            if (release == null) {
                log.error("发布 #{} 在启动后消失（租户 {}）——放弃执行", releaseId, tenantId);
                finished = true;
                return;
            }
            DeployTarget target = targetRepository.findById(tenantId, release.targetId()).orElse(null);
            if (target == null) {
                finishFailed(tenantId, release, null, DeployStage.PRE_CHECK,
                        "部署目标已不存在（可能已被删除）");
                finished = true;
                return;
            }
            String rollbackTo = release.kind() == ReleaseKind.ROLLBACK
                    ? previousSucceededVersion(tenantId, target.id(), release.rollbackOfReleaseId())
                    : lastSucceededVersion(tenantId, target.id());
            for (DeployStage stage : planOf(release)) {
                currentStage.set(stage);
                if (!runOneStage(tenantId, release, target, stage, rollbackTo)) {
                    finished = true;
                    return;
                }
            }
            finish(tenantId, release.markSucceeded(Instant.now()), ReleaseStatus.RUNNING, false);
            finished = true;
        } finally {
            // 看门狗：链没走完而发布还活跃（异常逃逸）→ 兜底落 FAILED，不留僵尸发布
            if (!finished) {
                watchdogFail(tenantId, releaseId, currentStage.get());
            }
        }
    }

    // ────────────────────────── 单段 ──────────────────────────

    /** 跑一段（含健康检查重试）。失败时就地落终态（含自动回滚）。 */
    private boolean runOneStage(
            long tenantId,
            DeploymentRelease release,
            DeployTarget target,
            DeployStage stage,
            String rollbackTo) {
        if (DeployScriptBuilder.commandOf(target, stage) == null) {
            // ⚠️ 健康检查未配置 → **不记 SKIPPED 行**（整段不存在，不是「跳过了一段」）
            if (stage != DeployStage.HEALTH_CHECK) {
                stageRunner.recordSkipped(tenantId, release.id(), stage, Instant.now());
            }
            return true;
        }
        if (stage == DeployStage.HEALTH_CHECK) {
            return runHealthCheck(tenantId, release, target, rollbackTo);
        }
        DeployStageRunner.StageResult result = stageRunner.run(
                tenantId, release, target, stage, rollbackTo, DEPLOY_COMMAND_TIMEOUT_SECONDS);
        if (result.succeeded()) {
            return true;
        }
        finishFailed(tenantId, release, target, stage, result.failureReason());
        return false;
    }

    /** 健康检查：最多 `retries` 次，间隔 `interval` 秒；**任一次成功即通过**。 */
    private boolean runHealthCheck(
            long tenantId, DeploymentRelease release, DeployTarget target, String rollbackTo) {
        int attempts = Math.max(1, target.healthCheckRetries());
        long intervalMillis = Math.max(0, target.healthCheckIntervalSeconds()) * 1000L;
        String lastReason = null;
        for (int attempt = 1; attempt <= attempts; attempt++) {
            DeployStageRunner.StageResult result = stageRunner.run(
                    tenantId,
                    release,
                    target,
                    DeployStage.HEALTH_CHECK,
                    rollbackTo,
                    DeployTarget.HEALTH_CHECK_ATTEMPT_TIMEOUT_SECONDS);
            if (result.succeeded()) {
                return true;
            }
            lastReason = result.failureReason();
            if (result.blocked()) {
                // ⚠️ 被危险命令闸门拒 → **不重试**（重试同一段被拒的命令没有意义）
                finishFailed(tenantId, release, target, DeployStage.HEALTH_CHECK, lastReason);
                return false;
            }
            if (attempt < attempts && intervalMillis > 0) {
                try {
                    Thread.sleep(intervalMillis);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    finishFailed(
                            tenantId, release, target, DeployStage.HEALTH_CHECK,
                            "健康检查等待被中断（平台正在关闭？）");
                    return false;
                }
            }
        }
        finishFailed(tenantId, release, target, DeployStage.HEALTH_CHECK, lastReason);
        return false;
    }

    // ────────────────────────── 终态 ──────────────────────────

    /** 失败终态（含「能回滚就先回滚」）。 */
    private void finishFailed(
            long tenantId,
            DeploymentRelease release,
            DeployTarget target,
            DeployStage failedStage,
            String reason) {
        boolean canRollback = target != null
                && release.kind() == ReleaseKind.DEPLOY
                && !failedStage.isBeforeDeploy()
                && target.hasRollbackCommand();
        if (canRollback) {
            DeployStageRunner.StageResult rollback = stageRunner.run(
                    tenantId,
                    release,
                    target,
                    DeployStage.ROLLBACK,
                    lastSucceededVersion(tenantId, target.id()),
                    DEPLOY_COMMAND_TIMEOUT_SECONDS);
            if (rollback.succeeded()) {
                finish(tenantId, release.markRolledBack(failedStage, Instant.now()),
                        ReleaseStatus.RUNNING, true);
                return;
            }
            reason = reason + "；回滚也失败：" + rollback.failureReason();
        }
        finish(tenantId, release.markFailed(failedStage, Instant.now()), ReleaseStatus.RUNNING, false);
        log.warn("发布 #{} 失败（阶段 {}，租户 {}）：{}", release.id(), failedStage, tenantId, reason);
    }

    /** 落终态 + 通知（**先落终态、后通知** —— 06 的顺序纪律）。 */
    private void finish(
            long tenantId, DeploymentRelease release, ReleaseStatus expected, boolean rolledBack) {
        if (!releaseRepository.transition(release, expected)) {
            log.warn("发布 #{} 的终态落库被抢先（期望 {} → {}）", release.id(), expected, release.status());
            return;
        }
        if (release.status() != ReleaseStatus.FAILED
                && release.status() != ReleaseStatus.ROLLED_BACK) {
            return; // ⚠️ SUCCEEDED **不发通知**（成功的发布是预期结果）
        }
        notificationAdapter.notifyReleaseFailed(
                tenantId,
                release.environmentNameSnapshot(),
                release.targetNameSnapshot(),
                release.versionLabel().value(),
                release.id(),
                release.failedStage() == null ? null : release.failedStage().name(),
                rolledBack,
                release.finishedAt());
    }

    /** 看门狗兜底（异常逃逸时的最后防线 —— 宁可标错阶段，不可留僵尸发布）。 */
    private void watchdogFail(long tenantId, long releaseId, DeployStage currentStage) {
        try {
            DeploymentRelease fresh = releaseRepository.findById(tenantId, releaseId).orElse(null);
            if (fresh == null || fresh.isTerminal()) {
                return;
            }
            log.error(
                    "发布 #{} 的执行线程异常逃逸（阶段 {}）——看门狗落 FAILED（租户 {}）",
                    releaseId, currentStage, tenantId);
            finish(
                    tenantId,
                    fresh.markFailed(
                            currentStage == null ? DeployStage.PRE_CHECK : currentStage, Instant.now()),
                    ReleaseStatus.RUNNING,
                    false);
        } catch (NexoraException fallbackFailure) {
            log.error("看门狗落 FAILED 失败（发布 #{}，租户 {}）", releaseId, tenantId, fallbackFailure);
        }
    }

    // ────────────────────────── 内部 ──────────────────────────

    /**
     * 本次发布的阶段计划。
     *
     * <p>⚠️ 主段由 {@link ReleaseKind#mainStage()} 决定 —— 这个判断<strong>只有一处</strong>。
     */
    private List<DeployStage> planOf(DeploymentRelease release) {
        return List.of(
                DeployStage.PRE_CHECK,
                DeployStage.BACKUP,
                release.kind().mainStage(),
                DeployStage.HEALTH_CHECK);
    }

    /** 该目标上一次成功发布的版本号（`NX_ROLLBACK_TO` 的来源；无 → {@code null}）。 */
    private String lastSucceededVersion(long tenantId, long targetId) {
        return releaseRepository
                .findLastSucceeded(tenantId, targetId)
                .map(last -> last.versionLabel().value())
                .orElse(null);
    }

    /** 手动回滚时查找被回滚发布之前的最近一次成功版本号，避免回滚到当前故障版本。 */
    private String previousSucceededVersion(long tenantId, long targetId, Long beforeReleaseId) {
        return releaseRepository
                .findPreviousSucceeded(tenantId, targetId, beforeReleaseId)
                .map(previous -> previous.versionLabel().value())
                .orElse(null);
    }
}
