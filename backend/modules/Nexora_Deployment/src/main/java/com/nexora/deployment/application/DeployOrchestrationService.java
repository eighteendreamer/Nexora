package com.nexora.deployment.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.deployment.application.command.CreateReleaseCommand;
import com.nexora.deployment.domain.DeployErrorCode;
import com.nexora.deployment.domain.model.DeployEnvironment;
import com.nexora.deployment.domain.model.DeployTarget;
import com.nexora.deployment.domain.model.DeploymentRelease;
import com.nexora.deployment.domain.model.ReleaseKind;
import com.nexora.deployment.domain.model.ReleaseStatus;
import com.nexora.deployment.domain.repository.DeploymentReleaseRepository;
import com.nexora.server.api.ServerQueryFacade;
import java.time.Instant;
import java.util.concurrent.ExecutorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 发布编排（{@code 01} D208 —— 「发起 / 开始 / 回滚」三个入口 + <strong>执行前的全部拒绝</strong>）。
 *
 * <pre>
 * request（发起）          ① 目标可用 + 环境存在 + 受保护环境必须配备份
 *                          ② 并发闸门（同目标至多一条活跃发布）
 *                          ③ 落库（状态由保护级别决定）+ 审计
 * start（开始执行，202 即返）① **执行前的拒绝全部前置**（目标停用 / 服务器不存在 / 缺备份）
 *                          ② 条件更新 APPROVED → RUNNING（0 行 = 被抢先 → 409）
 *                          ③ afterCommit 投递专用线程池 → {@link DeployExecutionService}
 * rollback（发起回滚）      ① 原发布必须已结束；② 目标仍可用；③ 落一条新发布
 * </pre>
 *
 * <h2>⚠️⚠️ 为什么投递必须等事务提交（不是理论风险）</h2>
 * <p>M14 在 2026-10-14 的集成测试实测过这个缺陷：在 {@code @Transactional} 方法体里
 * 直接 {@code executor.execute} → 工作线程可能抢在<strong>提交之前</strong>读/改那一行，
 * 而它<strong>不可见</strong>（PG 对未提交的行返回 0 行且不阻塞）→ 静默退出 →
 * 发布<strong>永远停在 APPROVED</strong>（202 但永不执行）。详见 {@link #submitAfterCommit}。
 *
 * <h2>⚠️ 后台线程<strong>没有</strong>租户上下文</h2>
 * <p>拦截器只绑请求线程。不绑定的话，执行链里的审计（危险命令被拒）会落到
 * 「未解析租户 0」，租户审计检索看不到这个安全事件 → 投递时 {@code set}，
 * {@code finally} 里 {@code clear}（M14 同款）。
 *
 * <h2>⚠️ 执行前的拒绝全部前置（{@code MEMORY.md} 4.19）</h2>
 * <p>目标停用 / 服务器不存在 / 受保护环境缺备份 —— 这些在 {@code start} 的
 * <strong>同步段</strong>就返回 4xx，<strong>不会</strong>变成「202 之后才失败」。
 *
 * <p>⚠️ 执行链（五段 + 自动回滚 + 通知）在 {@link DeployExecutionService} ——
 * 拆开的边界是<strong>事务与线程</strong>（本类的方法都是 {@code @Transactional}）。
 */
@Component("deployOrchestrationService")
public class DeployOrchestrationService {

    private static final Logger log = LoggerFactory.getLogger(DeployOrchestrationService.class);

    private final DeploymentReleaseRepository releaseRepository;

    private final EnvironmentQueryService environmentQueryService;

    private final DeployTargetQueryService targetQueryService;

    private final DeployReleaseQueryService releaseQueryService;

    private final DeployExecutionService executionService;

    private final DeployWriteSupport writeSupport;

    private final ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider;

    private final ExecutorService executor;

    /**
     * 构造。
     *
     * @param releaseRepository          发布仓储
     * @param environmentQueryService    环境查询（404 语义）
     * @param targetQueryService         目标查询（404 语义）
     * @param releaseQueryService        发布查询（404 语义）
     * @param executionService           执行链（五段 + 自动回滚）
     * @param writeSupport               写支持（审计）
     * @param serverQueryFacadeProvider  M10 门面（执行前的服务器存在性校验）
     * @param executor                   专用执行线程池（{@code deployRunExecutor}）
     */
    @SuppressWarnings("ParameterNumber")
    public DeployOrchestrationService(
            DeploymentReleaseRepository releaseRepository,
            EnvironmentQueryService environmentQueryService,
            DeployTargetQueryService targetQueryService,
            DeployReleaseQueryService releaseQueryService,
            DeployExecutionService executionService,
            DeployWriteSupport writeSupport,
            ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider,
            @Qualifier("deployRunExecutor") ExecutorService executor) {
        this.releaseRepository = releaseRepository;
        this.environmentQueryService = environmentQueryService;
        this.targetQueryService = targetQueryService;
        this.releaseQueryService = releaseQueryService;
        this.executionService = executionService;
        this.writeSupport = writeSupport;
        this.serverQueryFacadeProvider = serverQueryFacadeProvider;
        this.executor = executor;
    }

    // ────────────────────────── 发起 ──────────────────────────

    /**
     * 发起一次发布（端点 10 —— 201）。
     *
     * @param tenantId 租户
     * @param command  命令
     * @param operator 发起人
     * @param now      时间
     * @return 视图（状态可能是 `PENDING_APPROVAL` 或 `APPROVED`）
     * @throws NexoraException 缺确认（428）/ 目标不存在（404）/ 目标停用（409）/
     *      `PROTECTED` 缺备份命令（400）/ 已有活跃发布（409）
     */
    @Transactional
    public ReleaseView request(
            long tenantId, CreateReleaseCommand command, String operator, Instant now) {
        CommandSupport.requireConfirmed(command.confirmed(), "发起部署");
        if (command.targetId() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须指定部署目标");
        }
        DeployTarget target = targetQueryService.requireExisting(tenantId, command.targetId());
        if (!target.releasable()) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_TARGET_DISABLED, "该部署目标已停用（先启用再发布）");
        }
        DeployEnvironment environment =
                environmentQueryService.requireExisting(tenantId, target.environmentId());
        requireBackupForProtected(environment, target);
        requireNoActiveRelease(tenantId, target.id());

        DeploymentRelease created = releaseRepository.insert(DeploymentRelease.request(
                target,
                environment,
                command.versionLabel(),
                command.artifactRef(),
                ReleaseKind.DEPLOY,
                null,
                operator,
                now));
        writeSupport.audit(
                created.id(),
                DeployWriteSupport.ACTION_RELEASE_CREATE,
                true,
                "发起发布 #" + created.id() + "（" + environment.name().value() + " / "
                        + target.name().value() + " / " + created.versionLabel().value()
                        + "，保护级别 " + created.protectionSnapshot() + "）");
        return ReleaseView.of(created);
    }

    /**
     * 发起回滚（端点 17 —— 201 **新发布**）。
     *
     * <p>⚠️ 返回的是<strong>新发布</strong>，不是「原发布变成 `ROLLED_BACK`」：
     * 手动回滚是<strong>一次新的变更</strong>（它有自己的五段与历史）——
     * 原发布保持 `SUCCEEDED`（历史事实）。{@code ROLLED_BACK} 只用于
     * 「同一单内的自动回滚」。
     *
     * @param tenantId  租户
     * @param releaseId 被回滚的发布
     * @param confirmed 二次确认
     * @param operator  操作人
     * @param now       时间
     * @return 新发布的视图
     * @throws NexoraException 缺确认（428）/ 原发布不存在（404）/ 原发布未结束（409）/
     *      目标已删（404）/ 目标没有回滚命令（400）
     */
    @Transactional
    public ReleaseView rollback(
            long tenantId, long releaseId, Boolean confirmed, String operator, Instant now) {
        CommandSupport.requireConfirmed(confirmed, "发起回滚");
        DeploymentRelease original = releaseQueryService.requireExisting(tenantId, releaseId);
        if (!original.status().isExecutionTerminal()) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_RELEASE_STATE_INVALID,
                    "只有已结束的发布才能回滚（当前状态：" + original.status() + "）");
        }
        DeployTarget target = targetQueryService.requireExisting(tenantId, original.targetId());
        DeployEnvironment environment =
                environmentQueryService.requireExisting(tenantId, target.environmentId());
        requireNoActiveRelease(tenantId, target.id());

        DeploymentRelease created = releaseRepository.insert(DeploymentRelease.request(
                target,
                environment,
                original.versionLabel().value(),
                original.artifactRef() == null ? null : original.artifactRef().value(),
                ReleaseKind.ROLLBACK,
                original.id(),
                operator,
                now));
        writeSupport.audit(
                created.id(),
                DeployWriteSupport.ACTION_RELEASE_ROLLBACK,
                true,
                "发起回滚 #" + created.id() + "（回滚发布 #" + original.id() + "，目标 "
                        + target.name().value() + "）");
        return ReleaseView.of(created);
    }

    // ────────────────────────── 开始执行 ──────────────────────────

    /**
     * 开始执行（端点 16 —— **202 即返**）。
     *
     * @param tenantId  租户
     * @param releaseId 发布
     * @param confirmed 二次确认
     * @param now       时间
     * @return 视图（`RUNNING`）
     * @throws NexoraException 缺确认（428）/ 不存在（404）/ 状态不对（409）/
     *      目标停用（409）/ 服务器不存在（404）/ `PROTECTED` 缺备份（400）
     */
    @Transactional
    public ReleaseView start(long tenantId, long releaseId, Boolean confirmed, Instant now) {
        CommandSupport.requireConfirmed(confirmed, "开始执行部署");
        DeploymentRelease release = releaseQueryService.requireExisting(tenantId, releaseId);
        DeployTarget target = targetQueryService.requireExisting(tenantId, release.targetId());
        DeployEnvironment environment =
                environmentQueryService.requireExisting(tenantId, target.environmentId());

        // ① 执行前的拒绝全部前置（MEMORY 4.19）—— 不能变成「202 之后才失败」
        if (!target.releasable()) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_TARGET_DISABLED, "该部署目标已停用（先启用再发布）");
        }
        requireBackupForProtected(environment, target);
        requireServerExists(tenantId, target.serverId());

        // ② 状态机（APPROVED → RUNNING）—— 非法状态在这里 409（含 RUNNING / 终态）
        DeploymentRelease running = release.markRunning(now);
        if (!releaseRepository.transition(running, ReleaseStatus.APPROVED)) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_RELEASE_STATE_INVALID,
                    "这条发布已被他人开始执行（或状态已变化）—— 请刷新后查看");
        }
        writeSupport.audit(
                releaseId,
                DeployWriteSupport.ACTION_RELEASE_EXECUTE,
                true,
                "开始执行发布 #" + releaseId + "（" + target.name().value() + " / "
                        + release.versionLabel().value() + "）");

        // ③ afterCommit 投递（见类注释 —— 抢跑 = 静默退出）
        submitAfterCommit(() -> {
            TenantContext.set(String.valueOf(tenantId));
            try {
                executionService.execute(tenantId, releaseId);
            } finally {
                TenantContext.clear();
            }
        });
        return ReleaseView.of(running);
    }

    // ────────────────────────── 内部 ──────────────────────────

    /**
     * `PROTECTED` 环境的发布必须有备份命令（D204 —— **发起时**校验，不是保存时）。
     *
     * <p>为什么在发起时：备份是「能不能回退」的前提，而审批人批的是
     * 「这次变更可回退」。保存目标时不知道将来会不会发到受保护环境。
     */
    private void requireBackupForProtected(DeployEnvironment environment, DeployTarget target) {
        if (environment.requiresApproval() && !target.hasBackupCommand()) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_BACKUP_REQUIRED,
                    "受保护环境的发布必须先配置备份命令（否则无法回退）");
        }
    }

    /** 并发闸门（读侧 —— 能给出「在跑那条的 id」，库层唯一索引是真正的闸门）。 */
    private void requireNoActiveRelease(long tenantId, long targetId) {
        releaseRepository
                .findActiveByTarget(tenantId, targetId)
                .ifPresent(active -> {
                    throw new NexoraException(
                            DeployErrorCode.DEPLOY_RELEASE_ALREADY_ACTIVE,
                            "该部署目标已有进行中的发布 #" + active.id() + "（"
                                    + active.status() + "）—— 等它结束或先取消");
                });
    }

    /** 执行前校验服务器存在（悬空引用显式报错 —— 不是静默跳过）。 */
    private void requireServerExists(long tenantId, long serverId) {
        ServerQueryFacade facade = serverQueryFacadeProvider.getIfAvailable();
        if (facade == null) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_EXECUTOR_UNAVAILABLE,
                    "执行通道当前不可用（服务器模块缺失）—— 无法开始执行");
        }
        if (facade.findById(tenantId, serverId).isEmpty()) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_SERVER_NOT_FOUND, "部署目标指向的服务器不存在（可能已被删除）");
        }
    }

    /**
     * 把执行任务投递到专用线程池 —— <strong>若当前有事务，则等它提交后再投递</strong>。
     *
     * <p>为什么必须这样：工作线程的第一个动作是<strong>读发布行</strong>，
     * 而它只能看见<strong>已提交</strong>的行。抢在提交前跑 = 读到 0 行 = 静默退出
     * = 发布永远停在 `APPROVED`（M14 实测过的同一形态）。
     *
     * @param task 执行任务
     */
    private void submitAfterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            executor.execute(task);
                        }
                    });
            return;
        }
        executor.execute(task);
        log.debug("无活动事务，直接投递部署执行任务");
    }
}
