package com.nexora.deployment.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.deployment.domain.DeployErrorCode;
import java.time.Instant;
import java.util.Set;

/**
 * 发布单聚合（{@code 02-domain-model.md} §四 —— 本模块的核心）。
 *
 * <h2>⚠️⚠️ 没有 `version` 列：状态迁移用<strong>条件更新</strong></h2>
 * <p>发布单的并发是<strong>状态竞争</strong>（「谁能把它从 APPROVED 推到 RUNNING」），
 * 不是<strong>编辑冲突</strong>。因此仓储的迁移方法是
 * `WHERE status = <期望值>`，影响 0 行 = 被别人抢先 → <strong>跳过，不是报错</strong>
 * （{@code MEMORY.md} 4.15）。这与环境 / 目标的乐观锁是两回事，混用会让
 * 「两个人同时点开始」报出一个「请刷新重试」的错，而它其实不需要重试。
 *
 * <h2>⚠️ 快照字段（`targetNameSnapshot` / `environmentNameSnapshot` / `protectionSnapshot`）</h2>
 * <p>目标改名 / 软删、环境改保护级别之后，历史必须仍然<strong>解释得通</strong>：
 * 「这条发布当时是在什么保护级别下被批的」。因此三个值在<strong>发起时</strong>固定，
 * 之后<strong>永不更新</strong>。
 *
 * <h2>⚠️ 所有方法都 `requireStatus(...)`</h2>
 * <p>非法迁移 → 409 {@code DEPLOY_RELEASE_STATE_INVALID}。最常被撞到的是
 * 「执行中不能取消」（{@code 02} §4.2 的刻意决定）。
 */
public final class DeploymentRelease {

    /** 拒绝理由上限（与库层 `varchar(200)` 同宽）。 */
    public static final int MAX_REJECT_REASON_LENGTH = 200;

    /** 活跃态（与库层部分唯一索引的条件逐字一致）。 */
    private static final Set<ReleaseStatus> CANCELLABLE =
            Set.of(ReleaseStatus.PENDING_APPROVAL, ReleaseStatus.APPROVED);

    private final Long id;
    private final long tenantId;
    private final long targetId;
    private final String targetNameSnapshot;
    private final long environmentId;
    private final String environmentNameSnapshot;
    private final ProtectionLevel protectionSnapshot;
    private final VersionLabel versionLabel;
    private final ArtifactRef artifactRef;
    private final ReleaseKind kind;
    private final Long rollbackOfReleaseId;
    private final ReleaseStatus status;
    private final String requestedBy;
    private final Instant requestedAt;
    private final String approvedBy;
    private final Instant approvedAt;
    private final String rejectReason;
    private final Instant startedAt;
    private final Instant finishedAt;
    private final DeployStage failedStage;
    private final Instant createdAt;
    private final Instant updatedAt;

    private DeploymentRelease(
            Long id,
            long tenantId,
            long targetId,
            String targetNameSnapshot,
            long environmentId,
            String environmentNameSnapshot,
            ProtectionLevel protectionSnapshot,
            VersionLabel versionLabel,
            ArtifactRef artifactRef,
            ReleaseKind kind,
            Long rollbackOfReleaseId,
            ReleaseStatus status,
            String requestedBy,
            Instant requestedAt,
            String approvedBy,
            Instant approvedAt,
            String rejectReason,
            Instant startedAt,
            Instant finishedAt,
            DeployStage failedStage,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.targetId = targetId;
        this.targetNameSnapshot = targetNameSnapshot;
        this.environmentId = environmentId;
        this.environmentNameSnapshot = environmentNameSnapshot;
        this.protectionSnapshot = protectionSnapshot;
        this.versionLabel = versionLabel;
        this.artifactRef = artifactRef;
        this.kind = kind;
        this.rollbackOfReleaseId = rollbackOfReleaseId;
        this.status = status;
        this.requestedBy = requestedBy;
        this.requestedAt = requestedAt;
        this.approvedBy = approvedBy;
        this.approvedAt = approvedAt;
        this.rejectReason = rejectReason;
        this.startedAt = startedAt;
        this.finishedAt = finishedAt;
        this.failedStage = failedStage;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 发起一次发布（{@code 02} §4.6 的工厂）。
     *
     * <p>初始状态由<strong>环境的保护级别</strong>决定：
     * <ul>
     *   <li>`PROTECTED` → `PENDING_APPROVAL`（`approvedBy` 空）；</li>
     *   <li>`NORMAL` → `APPROVED`，`approvedBy = requestedBy`、
     *       `approvedAt = requestedAt` —— ⚠️ 这<strong>不是自批</strong>，
     *       而是<strong>如实记录「免审批」</strong>：`protectionSnapshot='NORMAL'` 与
     *       `approvedBy == requestedBy` 这两条一起读，就能看出「这次没有第二个人」。</li>
     * </ul>
     *
     * @param target              目标（提供名称快照与回滚能力）
     * @param environment         环境（提供名称快照与保护级别）
     * @param versionLabel        版本号
     * @param artifactRef         制品引用（可空）
     * @param kind                类型
     * @param rollbackOfReleaseId 被回滚的发布（`kind=DEPLOY` 时必须为空）
     * @param operator            发起人
     * @param now                 时间
     * @return 聚合（`id` 空）
     * @throws NexoraException 回滚类但目标没有回滚命令（400）/
     *      `kind` 与 `rollbackOfReleaseId` 不匹配（400）
     */
    public static DeploymentRelease request(
            DeployTarget target,
            DeployEnvironment environment,
            String versionLabel,
            String artifactRef,
            ReleaseKind kind,
            Long rollbackOfReleaseId,
            String operator,
            Instant now) {
        ReleaseKind actualKind = kind == null ? ReleaseKind.DEPLOY : kind;
        requireRollbackShape(actualKind, rollbackOfReleaseId);
        if (actualKind.isRollback() && !target.hasRollbackCommand()) {
            // ⚠️ 在工厂里拒（不是执行期）：用户点「回滚」时立刻告诉他
            //    「这个目标没有配置回滚命令」，而不是等五段跑起来才失败。
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_TARGET_COMMAND_INVALID,
                    "这个部署目标没有配置回滚命令（无法回滚）");
        }
        boolean protectedEnv = environment.requiresApproval();
        return new DeploymentRelease(
                null,
                target.tenantId(),
                target.id(),
                target.name().value(),
                environment.id(),
                environment.name().value(),
                environment.protectionLevel(),
                VersionLabel.of(versionLabel),
                ArtifactRef.of(artifactRef),
                actualKind,
                rollbackOfReleaseId,
                protectedEnv ? ReleaseStatus.PENDING_APPROVAL : ReleaseStatus.APPROVED,
                operator,
                now,
                protectedEnv ? null : operator,
                protectedEnv ? null : now,
                null,
                null,
                null,
                null,
                now,
                now);
    }

    /**
     * 从持久化状态恢复（仓储读回 —— 不再校验）。
     *
     * @param id                      标识
     * @param tenantId                租户
     * @param targetId                目标
     * @param targetNameSnapshot      目标名快照
     * @param environmentId           环境
     * @param environmentNameSnapshot 环境名快照
     * @param protectionSnapshot      保护级别快照
     * @param versionLabel            版本号
     * @param artifactRef             制品引用
     * @param kind                    类型
     * @param rollbackOfReleaseId     被回滚的发布
     * @param status                  状态
     * @param requestedBy             发起人
     * @param requestedAt             发起时间
     * @param approvedBy              审批人
     * @param approvedAt              审批时间
     * @param rejectReason            拒绝理由
     * @param startedAt               开始时间
     * @param finishedAt              结束时间
     * @param failedStage             失败阶段
     * @param createdAt               创建时间
     * @param updatedAt               更新时间
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static DeploymentRelease restore(
            Long id,
            long tenantId,
            long targetId,
            String targetNameSnapshot,
            long environmentId,
            String environmentNameSnapshot,
            ProtectionLevel protectionSnapshot,
            String versionLabel,
            String artifactRef,
            ReleaseKind kind,
            Long rollbackOfReleaseId,
            ReleaseStatus status,
            String requestedBy,
            Instant requestedAt,
            String approvedBy,
            Instant approvedAt,
            String rejectReason,
            Instant startedAt,
            Instant finishedAt,
            DeployStage failedStage,
            Instant createdAt,
            Instant updatedAt) {
        return new DeploymentRelease(
                id,
                tenantId,
                targetId,
                targetNameSnapshot,
                environmentId,
                environmentNameSnapshot,
                protectionSnapshot,
                VersionLabel.of(versionLabel),
                ArtifactRef.of(artifactRef),
                kind,
                rollbackOfReleaseId,
                status,
                requestedBy,
                requestedAt,
                approvedBy,
                approvedAt,
                rejectReason,
                startedAt,
                finishedAt,
                failedStage,
                createdAt,
                updatedAt);
    }

    // ────────────────────────── 状态迁移 ──────────────────────────

    /**
     * 审批（`PENDING_APPROVAL → APPROVED`）。
     *
     * @param operator 审批人
     * @param now      时间
     * @return 新实例
     * @throws NexoraException 状态不对（409）/ 自批（409）
     */
    public DeploymentRelease approve(String operator, Instant now) {
        requireStatus(ReleaseStatus.PENDING_APPROVAL, "审批");
        requireNotSelf(operator, "审批");
        return copy(
                ReleaseStatus.APPROVED,
                operator,
                now,
                rejectReason,
                startedAt,
                finishedAt,
                failedStage,
                now);
    }

    /**
     * 拒绝（`PENDING_APPROVAL → REJECTED`，`reason` 必填）。
     *
     * @param operator 审批人
     * @param reason   理由（必填 —— 它是审计的关键）
     * @param now      时间
     * @return 新实例
     * @throws NexoraException 状态不对（409）/ 自批（409）/ 理由空（400）
     */
    public DeploymentRelease reject(String operator, String reason, Instant now) {
        requireStatus(ReleaseStatus.PENDING_APPROVAL, "拒绝");
        requireNotSelf(operator, "拒绝");
        if (reason == null || reason.isBlank()) {
            // ⚠️ 用平台的 BAD_REQUEST 而不是借一个本模块的码：契约里没有
            //    「拒绝理由非法」这个错误码（`04` §四 的 20 个里没有），
            //    而借 `DEPLOY_NAME_INVALID` 会让调用方往「名称」方向查（`MEMORY.md` 4.5）。
            throw new NexoraException(
                    com.nexora.core.common.exception.ErrorCode.BAD_REQUEST, "拒绝理由不能为空");
        }
        String trimmed = reason.trim();
        if (trimmed.length() > MAX_REJECT_REASON_LENGTH) {
            throw new NexoraException(
                    com.nexora.core.common.exception.ErrorCode.BAD_REQUEST,
                    "拒绝理由不能超过 " + MAX_REJECT_REASON_LENGTH + " 个字符");
        }
        return copy(ReleaseStatus.REJECTED, null, null, trimmed, startedAt, finishedAt, failedStage, now);
    }

    /**
     * 取消（`PENDING_APPROVAL` / `APPROVED → CANCELLED`）。
     *
     * <p>⚠️⚠️ **`RUNNING` 上不可取消**：执行到一半取消会留下「目标机上不知道是哪个版本」
     * 的半成品状态 —— 比让它跑完再回滚<strong>更危险</strong>。
     * 文案要写明「结束后可发起回滚」，否则用户会以为平台坏了。
     *
     * @param operator 操作人
     * @param now      时间
     * @return 新实例
     * @throws NexoraException 状态不对（409 —— `RUNNING` 的文案特别说明）
     */
    public DeploymentRelease cancel(String operator, Instant now) {
        if (status == ReleaseStatus.RUNNING) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_RELEASE_STATE_INVALID,
                    "执行中的发布不能取消（半成品状态比跑完更危险）—— 等它结束后可发起回滚");
        }
        if (!CANCELLABLE.contains(status)) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_RELEASE_STATE_INVALID,
                    "当前状态（" + status + "）不允许取消");
        }
        return copy(ReleaseStatus.CANCELLED, approvedBy, approvedAt, null, startedAt, finishedAt, failedStage, now);
    }

    /**
     * 开始执行（`APPROVED → RUNNING`）。
     *
     * @param now 时间
     * @return 新实例
     * @throws NexoraException 状态不对（409）
     */
    public DeploymentRelease markRunning(Instant now) {
        requireStatus(ReleaseStatus.APPROVED, "开始执行");
        return copy(ReleaseStatus.RUNNING, approvedBy, approvedAt, null, now, null, null, now);
    }

    /**
     * 成功（`RUNNING → SUCCEEDED`）。
     *
     * @param now 时间
     * @return 新实例
     * @throws NexoraException 状态不对（409）
     */
    public DeploymentRelease markSucceeded(Instant now) {
        requireStatus(ReleaseStatus.RUNNING, "标记成功");
        return copy(ReleaseStatus.SUCCEEDED, approvedBy, approvedAt, null, startedAt, now, null, now);
    }

    /**
     * 失败（`RUNNING → FAILED`，未回滚）。
     *
     * @param stage 失败阶段
     * @param now   时间
     * @return 新实例
     * @throws NexoraException 状态不对（409）
     */
    public DeploymentRelease markFailed(DeployStage stage, Instant now) {
        requireStatus(ReleaseStatus.RUNNING, "标记失败");
        return copy(ReleaseStatus.FAILED, approvedBy, approvedAt, null, startedAt, now, stage, now);
    }

    /**
     * 失败且同单内自动回滚成功（`RUNNING → ROLLED_BACK`）。
     *
     * <p>⚠️ `failedStage` 记的是<strong>失败的那一段</strong>（不是 `ROLLBACK`）——
     * 「在哪一段失败的」才是用户要的信息；回滚是否成功由 `status` 表达。
     *
     * @param stage 失败阶段
     * @param now   时间
     * @return 新实例
     * @throws NexoraException 状态不对（409）
     */
    public DeploymentRelease markRolledBack(DeployStage stage, Instant now) {
        requireStatus(ReleaseStatus.RUNNING, "标记已回滚");
        return copy(ReleaseStatus.ROLLED_BACK, approvedBy, approvedAt, null, startedAt, now, stage, now);
    }

    // ────────────────────────── 判据 ──────────────────────────

    /**
     * 是否终态。
     *
     * @return {@code true} 表示已结束
     */
    public boolean isTerminal() {
        return status.isTerminal();
    }

    /**
     * 是否活跃（占并发闸门）。
     *
     * @return {@code true} 表示活跃
     */
    public boolean isActive() {
        return status.isActive();
    }

    /**
     * 状态断言（非法迁移 → 409）。
     *
     * @param expected 期望状态
     * @param action   动作名（进消息）
     */
    private void requireStatus(ReleaseStatus expected, String action) {
        if (status != expected) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_RELEASE_STATE_INVALID,
                    "当前状态（" + status + "）不能" + action);
        }
    }

    /**
     * 四眼断言（审批人 ≠ 发起人）。
     *
     * @param operator 审批人
     * @param action   动作名（进消息）
     */
    private void requireNotSelf(String operator, String action) {
        if (operator != null && operator.equals(requestedBy)) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_SELF_APPROVAL,
                    "不能" + action + "自己发起的发布（四眼原则）—— 请让其他人处理");
        }
    }

    /**
     * `kind` 与 `rollbackOfReleaseId` 的双向形状（与库层 CHECK 同源）。
     *
     * @param kind                类型
     * @param rollbackOfReleaseId 被回滚的发布
     */
    private static void requireRollbackShape(ReleaseKind kind, Long rollbackOfReleaseId) {
        if (kind.isRollback() && rollbackOfReleaseId == null) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_RELEASE_STATE_INVALID, "回滚类发布必须指明被回滚的发布");
        }
        if (!kind.isRollback() && rollbackOfReleaseId != null) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_RELEASE_STATE_INVALID, "普通部署不能指定被回滚的发布");
        }
    }

    /** 状态迁移的复制（字段顺序与构造器一致 —— 少写一个就会静默丢字段）。 */
    @SuppressWarnings("ParameterNumber")
    private DeploymentRelease copy(
            ReleaseStatus newStatus,
            String newApprovedBy,
            Instant newApprovedAt,
            String newRejectReason,
            Instant newStartedAt,
            Instant newFinishedAt,
            DeployStage newFailedStage,
            Instant now) {
        return new DeploymentRelease(
                id,
                tenantId,
                targetId,
                targetNameSnapshot,
                environmentId,
                environmentNameSnapshot,
                protectionSnapshot,
                versionLabel,
                artifactRef,
                kind,
                rollbackOfReleaseId,
                newStatus,
                requestedBy,
                requestedAt,
                newApprovedBy,
                newApprovedAt,
                newRejectReason,
                newStartedAt,
                newFinishedAt,
                newFailedStage,
                createdAt,
                now);
    }

    /** @return 标识 */
    public Long id() {
        return id;
    }

    /** @return 租户 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 目标 */
    public long targetId() {
        return targetId;
    }

    /** @return 目标名快照 */
    public String targetNameSnapshot() {
        return targetNameSnapshot;
    }

    /** @return 环境 */
    public long environmentId() {
        return environmentId;
    }

    /** @return 环境名快照 */
    public String environmentNameSnapshot() {
        return environmentNameSnapshot;
    }

    /** @return 保护级别快照 */
    public ProtectionLevel protectionSnapshot() {
        return protectionSnapshot;
    }

    /** @return 版本号 */
    public VersionLabel versionLabel() {
        return versionLabel;
    }

    /** @return 制品引用（可空） */
    public ArtifactRef artifactRef() {
        return artifactRef;
    }

    /** @return 类型 */
    public ReleaseKind kind() {
        return kind;
    }

    /** @return 被回滚的发布（可空） */
    public Long rollbackOfReleaseId() {
        return rollbackOfReleaseId;
    }

    /** @return 状态 */
    public ReleaseStatus status() {
        return status;
    }

    /** @return 发起人 */
    public String requestedBy() {
        return requestedBy;
    }

    /** @return 发起时间 */
    public Instant requestedAt() {
        return requestedAt;
    }

    /** @return 审批人（可空） */
    public String approvedBy() {
        return approvedBy;
    }

    /** @return 审批时间（可空） */
    public Instant approvedAt() {
        return approvedAt;
    }

    /** @return 拒绝理由（可空） */
    public String rejectReason() {
        return rejectReason;
    }

    /** @return 开始时间（可空） */
    public Instant startedAt() {
        return startedAt;
    }

    /** @return 结束时间（可空） */
    public Instant finishedAt() {
        return finishedAt;
    }

    /** @return 失败阶段（可空） */
    public DeployStage failedStage() {
        return failedStage;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 更新时间 */
    public Instant updatedAt() {
        return updatedAt;
    }
}
