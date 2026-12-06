package com.nexora.cicd.domain.model;

import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;

/**
 * 流水线运行（聚合根，{@code 02-domain-model.md} §四 —— 状态机 + 快照字段 + 取消位）。
 *
 * <h2>⚠️ 状态机（{@code 02} §4.2 —— 每条转换的前置校验都在这里）</h2>
 * <pre>
 * （新建）→ PENDING
 * PENDING → RUNNING（{@link #markRunning}——**条件更新由仓储做**：WHERE status='PENDING'）
 * RUNNING → SUCCEEDED（{@link #markSucceeded}）/ FAILED（{@link #markFailed}）/
 *           CANCELLED（{@link #markCancelled}——步间检查取消位后）
 * PENDING → CANCELLED（允许——没跑过就停是干净的）
 * 终态 → 任何（全部拒绝——重试 = 新 run，D7）
 * </pre>
 * ⚠️ **自转换显式拒绝**（{@code RUNNING → RUNNING} 等——照 5.10 的「自转换最易漏」纪律）。
 *
 * <h2>⚠️ 双向形状（{@code 02} §4.3）由方法保证</h2>
 * <p>PENDING 无两个时间、RUNNING 只有 {@code startedAt}、SUCCEEDED/FAILED 双全
 * （FAILED 必带失败步名）、CANCELLED 的 {@code startedAt} **可空**（未启动前可取消）——
 * 库层另有 {@code ck_ci_run_status_shape} 五态各一条兜底。
 *
 * <h2>⚠️ 取消是「请求」不是「保证」（D106）</h2>
 * <p>{@link #requestCancel} 只置位；真正的停止发生在执行线程的**步间检查**——
 * 进行中的那一步**跑完才停**（M10 门面无取消 API）。界面与错误文案都不许说「立即停止」。
 *
 * <h2>⚠️ 没有软删</h2>
 * <p>它不软删（保留期滚动删除——D109）；「消失」只有一种原因：超期。
 */
public class PipelineRun {

    /** {@code pipeline_name_snapshot} 上限（与库层 varchar(64) 同宽）。 */
    private static final int MAX_SNAPSHOT_LENGTH = 64;

    /** {@code triggered_by} 上限（与库层 varchar(128) 同宽）。 */
    private static final int MAX_TRIGGERED_BY_LENGTH = 128;

    /** {@code failed_step_name} 上限（与库层 varchar(128) 同宽）。 */
    private static final int MAX_STEP_NAME_LENGTH = 128;

    /** {@code git_branch} 上限（与库层 varchar(128) 同宽）。 */
    private static final int MAX_GIT_BRANCH_LENGTH = 128;

    /** {@code commit_sha} 上限（与库层 varchar(64) 同宽）。 */
    private static final int MAX_COMMIT_SHA_LENGTH = 64;

    private Long id;

    private final long tenantId;

    private final long pipelineId;

    /** 名称快照（改名的既有判据——旧 run 不改史）。 */
    private final String pipelineNameSnapshot;

    private final long repositoryId;

    /** **这条 run 用的定义版本**（D201 的核心可追溯——配合 revision 表直取当时 YAML）。 */
    private final int revisionNo;

    /** 执行目标快照（runner 换台不改旧 run）。 */
    private final long runnerServerId;

    private final TriggerKind triggerKind;

    private final String triggeredBy;

    private RunStatus status;

    /** 仅 FAILED 有值（双向形状——见类注释）。 */
    private String failedStepName;

    private boolean cancelRequested;

    private Instant startedAt;

    private Instant finishedAt;

    private final Long retryOfRunId;

    /** 本次运行对应的 Git 分支快照（可空）。 */
    private final String gitBranch;

    /** 本次运行对应的 Git 提交 SHA 快照（可空）。 */
    private final String commitSha;

    private final Instant createdAt;

    private Instant updatedAt;

    /**
     * 新建运行（PENDING；无时间戳、无取消位——一切从 {@link #markRunning} 开始）。
     *
     * @param tenantId             租户
     * @param pipelineId           流水线
     * @param pipelineNameSnapshot 名称快照
     * @param repositoryId         归属仓库
     * @param revisionNo           定义版本
     * @param runnerServerId       执行目标
     * @param triggerKind          触发来源（四值）
     * @param triggeredBy          触发者（Manual = 操作者；webhook = {@code webhook:<repoId>}；
     *                             schedule = {@code scheduler}；retry = 原操作者）
     * @param retryOfRunId         重试链（非重试为 {@code null}）
     * @param now                  时间
     */
    public PipelineRun(
            long tenantId,
            long pipelineId,
            String pipelineNameSnapshot,
            long repositoryId,
            int revisionNo,
            long runnerServerId,
            TriggerKind triggerKind,
            String triggeredBy,
            Long retryOfRunId,
            Instant now) {
        this(
                tenantId,
                pipelineId,
                pipelineNameSnapshot,
                repositoryId,
                revisionNo,
                runnerServerId,
                triggerKind,
                triggeredBy,
                retryOfRunId,
                null,
                null,
                now);
    }

    /**
     * 新建运行（含可选 Git 分支与提交 SHA 快照）。
     *
     * @param tenantId             租户
     * @param pipelineId           流水线
     * @param pipelineNameSnapshot 名称快照
     * @param repositoryId         归属仓库
     * @param revisionNo           定义版本
     * @param runnerServerId       执行目标
     * @param triggerKind          触发来源
     * @param triggeredBy          触发者
     * @param retryOfRunId         重试链（可空）
     * @param gitBranch            Git 分支（可空）
     * @param commitSha            Git 提交 SHA（可空）
     * @param now                  时间
     */
    public PipelineRun(
            long tenantId,
            long pipelineId,
            String pipelineNameSnapshot,
            long repositoryId,
            int revisionNo,
            long runnerServerId,
            TriggerKind triggerKind,
            String triggeredBy,
            Long retryOfRunId,
            String gitBranch,
            String commitSha,
            Instant now) {
        this.id = null;
        this.tenantId = tenantId;
        this.pipelineId = requirePositive(pipelineId, "流水线");
        this.pipelineNameSnapshot = requireSnapshot(pipelineNameSnapshot);
        this.repositoryId = requirePositive(repositoryId, "归属仓库");
        if (revisionNo < 1) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "定义版本非法");
        }
        this.revisionNo = revisionNo;
        this.runnerServerId = requirePositive(runnerServerId, "执行器服务器");
        this.triggerKind = require(triggerKind, "触发来源");
        this.triggeredBy = requireTriggeredBy(triggeredBy);
        this.status = RunStatus.PENDING;
        this.failedStepName = null;
        this.cancelRequested = false;
        this.startedAt = null;
        this.finishedAt = null;
        this.retryOfRunId = retryOfRunId;
        this.gitBranch = normalizeGitBranch(gitBranch);
        this.commitSha = normalizeCommitSha(commitSha);
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** 全状态私有构造（恢复用）。 */
    private PipelineRun(
            long tenantId,
            long pipelineId,
            String pipelineNameSnapshot,
            long repositoryId,
            int revisionNo,
            long runnerServerId,
            TriggerKind triggerKind,
            String triggeredBy,
            RunStatus status,
            String failedStepName,
            boolean cancelRequested,
            Instant startedAt,
            Instant finishedAt,
            Long retryOfRunId,
            String gitBranch,
            String commitSha,
            Instant createdAt,
            Instant updatedAt) {
        this.tenantId = tenantId;
        this.pipelineId = pipelineId;
        this.pipelineNameSnapshot = pipelineNameSnapshot;
        this.repositoryId = repositoryId;
        this.revisionNo = revisionNo;
        this.runnerServerId = runnerServerId;
        this.triggerKind = triggerKind;
        this.triggeredBy = triggeredBy;
        this.status = status;
        this.failedStepName = failedStepName;
        this.cancelRequested = cancelRequested;
        this.startedAt = startedAt;
        this.finishedAt = finishedAt;
        this.retryOfRunId = retryOfRunId;
        this.gitBranch = gitBranch;
        this.commitSha = commitSha;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 从持久层恢复（仓储专用，兼容旧签名）。
     */
    public static PipelineRun restore(
            Long id,
            long tenantId,
            long pipelineId,
            String pipelineNameSnapshot,
            long repositoryId,
            int revisionNo,
            long runnerServerId,
            TriggerKind triggerKind,
            String triggeredBy,
            RunStatus status,
            String failedStepName,
            boolean cancelRequested,
            Instant startedAt,
            Instant finishedAt,
            Long retryOfRunId,
            Instant createdAt,
            Instant updatedAt) {
        return restore(
                id, tenantId, pipelineId, pipelineNameSnapshot, repositoryId, revisionNo,
                runnerServerId, triggerKind, triggeredBy, status, failedStepName, cancelRequested,
                startedAt, finishedAt, retryOfRunId, null, null, createdAt, updatedAt);
    }

    /**
     * 从持久层恢复（含 Git 元数据）。
     */
    public static PipelineRun restore(
            Long id,
            long tenantId,
            long pipelineId,
            String pipelineNameSnapshot,
            long repositoryId,
            int revisionNo,
            long runnerServerId,
            TriggerKind triggerKind,
            String triggeredBy,
            RunStatus status,
            String failedStepName,
            boolean cancelRequested,
            Instant startedAt,
            Instant finishedAt,
            Long retryOfRunId,
            String gitBranch,
            String commitSha,
            Instant createdAt,
            Instant updatedAt) {
        PipelineRun run = new PipelineRun(
                tenantId, pipelineId, pipelineNameSnapshot, repositoryId, revisionNo, runnerServerId,
                triggerKind, triggeredBy, status, failedStepName, cancelRequested, startedAt,
                finishedAt, retryOfRunId, gitBranch, commitSha, createdAt, updatedAt);
        run.id = id;
        return run;
    }

    // ────────────────────────── 状态机 ──────────────────────────

    /**
     * {@code PENDING → RUNNING}（置 {@code startedAt}）。
     *
     * <p>⚠️ 竞态防线在仓储：条件更新 {@code WHERE status='PENDING'}——**谁命中谁执行**；
     * 这里的校验是聚合层的自洽（不是并发防线）。
     *
     * @param now 时间
     */
    public void markRunning(Instant now) {
        if (status == RunStatus.RUNNING) {
            throw new NexoraException(CiErrorCode.CI_RUN_ALREADY_RUNNING, "该运行已在执行中");
        }
        requireStatus(RunStatus.PENDING, "启动");
        this.status = RunStatus.RUNNING;
        this.startedAt = now;
        this.updatedAt = now;
    }

    /**
     * {@code RUNNING → SUCCEEDED}。
     *
     * @param now 时间
     */
    public void markSucceeded(Instant now) {
        requireStatus(RunStatus.RUNNING, "成功结束");
        this.status = RunStatus.SUCCEEDED;
        this.finishedAt = now;
        this.updatedAt = now;
    }

    /**
     * {@code RUNNING → FAILED}（**必带失败步名**——双向形状）。
     *
     * @param stepName 失败步骤名
     * @param now      时间
     */
    public void markFailed(String stepName, Instant now) {
        requireStatus(RunStatus.RUNNING, "失败结束");
        if (stepName == null || stepName.isBlank() || stepName.length() > MAX_STEP_NAME_LENGTH) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "失败步骤名非法（1–128 字符）");
        }
        this.status = RunStatus.FAILED;
        this.failedStepName = stepName;
        this.finishedAt = now;
        this.updatedAt = now;
    }

    /**
     * {@code RUNNING | PENDING → CANCELLED}（执行线程在**步间**检查取消位后调用）。
     *
     * @param now 时间
     */
    public void markCancelled(Instant now) {
        if (status != RunStatus.RUNNING && status != RunStatus.PENDING) {
            throw new NexoraException(
                    CiErrorCode.CI_RUN_ALREADY_FINISHED, "该运行已结束（不能取消）");
        }
        this.status = RunStatus.CANCELLED;
        this.finishedAt = now;
        this.updatedAt = now;
    }

    /**
     * 请求取消（**只置位、幂等**——「中止是请求不是保证」，D106）。
     *
     * <p>⚠️ 三种情形的处置（{@code 04} §一 + {@code 02} §七 的落点）：
     * <ul>
     *   <li>活跃（PENDING/RUNNING）→ 置位（已置位则 no-op——幂等）；</li>
     *   <li>已 CANCELLED → **no-op**（「对已 CANCELLED 再取消 → 200 无操作」逐字）；</li>
     *   <li>SUCCEEDED / FAILED → 拒（{@code CI_RUN_ALREADY_FINISHED}——「对终态 run 的
     *       非法动作」）。</li>
     * </ul>
     */
    public void requestCancel() {
        if (status == RunStatus.CANCELLED) {
            return;
        }
        if (status.isTerminal()) {
            throw new NexoraException(
                    CiErrorCode.CI_RUN_ALREADY_FINISHED, "该运行已结束（不能取消）");
        }
        this.cancelRequested = true;
    }

    // ────────────────────────── 取值 ──────────────────────────

    public Long id() {
        return id;
    }

    public long tenantId() {
        return tenantId;
    }

    public long pipelineId() {
        return pipelineId;
    }

    public String pipelineNameSnapshot() {
        return pipelineNameSnapshot;
    }

    public long repositoryId() {
        return repositoryId;
    }

    public int revisionNo() {
        return revisionNo;
    }

    public long runnerServerId() {
        return runnerServerId;
    }

    public TriggerKind triggerKind() {
        return triggerKind;
    }

    public String triggeredBy() {
        return triggeredBy;
    }

    public RunStatus status() {
        return status;
    }

    public String failedStepName() {
        return failedStepName;
    }

    public boolean cancelRequested() {
        return cancelRequested;
    }

    public Instant startedAt() {
        return startedAt;
    }

    public Instant finishedAt() {
        return finishedAt;
    }

    public Long retryOfRunId() {
        return retryOfRunId;
    }

    public String gitBranch() {
        return gitBranch;
    }

    public String commitSha() {
        return commitSha;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    /** 是否活跃（并发闸门的语义视图）。 */
    public boolean isActive() {
        return status.isActive();
    }

    /** 是否终态。 */
    public boolean isTerminal() {
        return status.isTerminal();
    }

    // ────────────────────────── 内部 ──────────────────────────

    /** 前置状态校验（非法/自转换统一出口——终态的消息用 ALREADY_FINISHED，见 02 §4.2 表）。 */
    private void requireStatus(RunStatus expected, String action) {
        if (status == expected) {
            return;
        }
        if (status.isTerminal()) {
            throw new NexoraException(
                    CiErrorCode.CI_RUN_ALREADY_FINISHED, "该运行已结束（不能" + action + "）");
        }
        throw new NexoraException(
                ErrorCode.BAD_REQUEST,
                "运行状态不允许该操作（当前 " + status + "，需要 " + expected + "：" + action + "）");
    }

    private static String requireSnapshot(String snapshot) {
        if (snapshot == null || snapshot.isBlank()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "流水线名称快照不能为空");
        }
        if (snapshot.length() > MAX_SNAPSHOT_LENGTH) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "流水线名称快照不能超过 64 个字符");
        }
        return snapshot;
    }

    private static String requireTriggeredBy(String triggeredBy) {
        if (triggeredBy == null || triggeredBy.isBlank()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "触发者不能为空");
        }
        if (triggeredBy.length() > MAX_TRIGGERED_BY_LENGTH) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "触发者不能超过 128 个字符");
        }
        return triggeredBy;
    }

    private static long requirePositive(long value, String field) {
        if (value <= 0) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, field + "标识非法");
        }
        return value;
    }

    private static <T> T require(T value, String field) {
        if (value == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, field + "不能为空");
        }
        return value;
    }

    private static String normalizeGitBranch(String gitBranch) {
        if (gitBranch == null || gitBranch.isBlank()) {
            return null;
        }
        String trimmed = gitBranch.trim();
        if (trimmed.length() > MAX_GIT_BRANCH_LENGTH || trimmed.chars().anyMatch(Character::isWhitespace)) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "Git 分支名非法（1–128 字符，不可包含空白）");
        }
        return trimmed;
    }

    private static String normalizeCommitSha(String commitSha) {
        if (commitSha == null || commitSha.isBlank()) {
            return null;
        }
        String trimmed = commitSha.trim();
        if (trimmed.length() > MAX_COMMIT_SHA_LENGTH || trimmed.chars().anyMatch(Character::isWhitespace)) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "Git 提交 SHA 非法（1–64 字符，不可包含空白）");
        }
        return trimmed;
    }
}
