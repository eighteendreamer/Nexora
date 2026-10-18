package com.nexora.deployment.application;

import com.nexora.core.common.text.Utf8Text;
import com.nexora.deployment.domain.model.DeployStage;
import com.nexora.deployment.domain.model.DeployTarget;
import com.nexora.deployment.domain.model.DeploymentRelease;
import com.nexora.deployment.domain.model.DeploymentStep;
import com.nexora.deployment.domain.repository.DeploymentStepRepository;
import com.nexora.deployment.domain.service.DeployScriptBuilder;
import com.nexora.deployment.infrastructure.DeploySettings;
import com.nexora.server.api.CommandGateFacade;
import com.nexora.server.api.CommandOrigin;
import com.nexora.server.api.CommandOutcome;
import com.nexora.server.api.ServerExecutionFacade;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 单个阶段的执行器（{@code 01} D209 的落点 —— 「五段」里<strong>一段</strong>的完整动作）。
 *
 * <h2>⚠️⚠️ 危险命令闸门：<strong>CONFIRM 也拒</strong>（fail-closed）</h2>
 * <p>部署由后台线程执行，<strong>没有人在旁边点确认</strong> —— 因此
 * {@code CONFIRM} 与 {@code DENY} 一样按拒绝处理（与 M14 的 D102 逐字相同）。
 * 命中即：该阶段 `FAILED` + <strong>审计（安全事件永远留痕）</strong> + 不重试。
 *
 * <h2>⚠️ 顺序：<strong>先截断、后落库</strong></h2>
 * <p>输出上限是配置的 KB（字节口径）—— 用 {@code Utf8Text.truncate}
 * （{@code TD-17}：不切断代理对，否则会落进非法的半个字符）。
 * 截断位 {@code truncated} 如实落库，页面据此提示「输出被截断」
 * （{@code 04} §3.4 的状态位，不是错误码）。
 *
 * <h2>⚠️ 通道异常 → 退出码 {@value DeploymentStep#CHANNEL_FAILURE_EXIT_CODE}</h2>
 * <p>「命令没跑起来」与「命令跑了但失败」都记 {@code FAILED}，但退出码不同 ——
 * 前者是 {@code -1}（哨兵），后者是真实退出码。用户据此判断「该改脚本」还是
 * 「该查服务器」。
 */
@Component("deployStageRunner")
public class DeployStageRunner {

    /** 部署命令的单段超时（秒 —— M10 门面的硬上限 600s）。 */
    private static final int DEPLOY_COMMAND_TIMEOUT_SECONDS = 600;

    /** M10 门面的输出硬上限（4 MiB —— 透传；阶段级截断另由配置夹取）。 */
    private static final int MAX_OUTPUT_BYTES = 4 * 1024 * 1024;

    private final DeploymentStepRepository stepRepository;

    private final DeploySettings settings;

    private final DeployWriteSupport writeSupport;

    private final ObjectProvider<ServerExecutionFacade> executionFacadeProvider;

    private final ObjectProvider<CommandGateFacade> commandGateProvider;

    /**
     * 构造。
     *
     * @param stepRepository          部署历史仓储（append-only）
     * @param settings                配置（输出上限）
     * @param writeSupport            写支持（审计）
     * @param executionFacadeProvider M10 执行门面（缺失 → 阶段失败）
     * @param commandGateProvider     M10 危险命令闸门（缺失 → 阶段失败 —— fail-closed）
     */
    public DeployStageRunner(
            DeploymentStepRepository stepRepository,
            DeploySettings settings,
            DeployWriteSupport writeSupport,
            ObjectProvider<ServerExecutionFacade> executionFacadeProvider,
            ObjectProvider<CommandGateFacade> commandGateProvider) {
        this.stepRepository = stepRepository;
        this.settings = settings;
        this.writeSupport = writeSupport;
        this.executionFacadeProvider = executionFacadeProvider;
        this.commandGateProvider = commandGateProvider;
    }

    /**
     * 执行一段（**一次尝试** —— 健康检查的重试由调用方循环）。
     *
     * @param tenantId   租户
     * @param release    发布（版本号 / 制品引用 / 操作人）
     * @param target     目标（五段命令 / 服务器 / 目录）
     * @param stage      阶段
     * @param rollbackTo 上一次成功发布的版本（仅 `ROLLBACK` 阶段用）
     * @param timeoutSeconds 本次尝试的超时
     * @return 结果
     */
    public StageResult run(
            long tenantId,
            DeploymentRelease release,
            DeployTarget target,
            DeployStage stage,
            String rollbackTo,
            int timeoutSeconds) {
        String command = DeployScriptBuilder.build(target, release, stage, rollbackTo);

        CommandGateFacade gate = commandGateProvider.getIfAvailable();
        if (gate == null) {
            return failWithoutRun(
                    tenantId, release.id(), stage, "执行通道不可用（服务器模块缺失）——无法判定危险命令");
        }
        CommandGateFacade.CommandGateDecision decision = gate.decide(command);
        if (decision.verdict() != CommandGateFacade.GateVerdict.ALLOW) {
            String reason = "命令命中危险规则 " + decision.ruleId() + "：" + decision.reason()
                    + "（请改写部署脚本）";
            // 安全事件 —— **永远写审计**（D214）
            writeSupport.audit(
                    release.id(),
                    DeployWriteSupport.ACTION_STEP_DANGEROUS_COMMAND,
                    true,
                    "发布 #" + release.id() + " 的阶段 " + stage + " 命中规则 " + decision.ruleId());
            failWithoutRun(tenantId, release.id(), stage, reason);
            return new StageResult(false, true, reason);
        }

        ServerExecutionFacade execution = executionFacadeProvider.getIfAvailable();
        if (execution == null) {
            return failWithoutRun(
                    tenantId, release.id(), stage, "执行通道不可用（服务器模块缺失）");
        }

        Instant startedAt = Instant.now();
        CommandOutcome outcome;
        try {
            Optional<CommandOutcome> result = execution.execute(
                    tenantId,
                    target.serverId(),
                    command,
                    Duration.ofSeconds(timeoutSeconds),
                    MAX_OUTPUT_BYTES,
                    release.requestedBy(),
                    CommandOrigin.USER);
            if (result.isEmpty()) {
                return failWithoutRun(
                        tenantId, release.id(), stage, "部署目标指向的服务器不存在（可能已被删除）");
            }
            outcome = result.orElseThrow();
        } catch (com.nexora.core.common.exception.NexoraException channelError) {
            // ⚠️ 通道异常（未配凭据 / 不可达 / 超时）—— 命令可能根本没跑起来
            record(
                    tenantId,
                    release.id(),
                    stage,
                    false,
                    DeploymentStep.CHANNEL_FAILURE_EXIT_CODE,
                    channelError.getMessage(),
                    startedAt);
            return new StageResult(false, false, channelError.getMessage());
        }

        Instant finishedAt = Instant.now();
        String merged = outcome.stderr().isEmpty()
                ? outcome.stdout()
                : outcome.stdout() + (outcome.stdout().isEmpty() ? "" : "\n") + outcome.stderr();
        int maxBytes = settings.maxOutputKb(tenantId) * 1024;
        String bounded = Utf8Text.truncate(merged, maxBytes);
        boolean truncated = outcome.truncated() || bounded.length() < merged.length();
        record(
                tenantId,
                release.id(),
                stage,
                outcome.succeeded(),
                outcome.exitCode(),
                bounded,
                truncated,
                startedAt,
                finishedAt);
        String failure = outcome.succeeded() ? null : "退出码 " + outcome.exitCode();
        return new StageResult(outcome.succeeded(), false, failure);
    }

    /**
     * 记一条 `SKIPPED`（该段未配置 —— ⚠️ 退出码与输出都是 {@code null}）。
     *
     * @param tenantId  租户
     * @param releaseId 发布
     * @param stage     阶段
     * @param at        时间
     */
    public void recordSkipped(long tenantId, long releaseId, DeployStage stage, Instant at) {
        stepRepository.insert(DeploymentStep.skipped(tenantId, releaseId, stage, at));
    }

    /** 通道不可用的失败（记一条 `FAILED` + 退出码哨兵）。 */
    private StageResult failWithoutRun(long tenantId, long releaseId, DeployStage stage, String reason) {
        record(
                tenantId,
                releaseId,
                stage,
                false,
                DeploymentStep.CHANNEL_FAILURE_EXIT_CODE,
                reason,
                Instant.now());
        return new StageResult(false, false, reason);
    }

    /** 记录一条「跑了」的阶段（`output` 已截断）。 */
    private void record(
            long tenantId,
            long releaseId,
            DeployStage stage,
            boolean succeeded,
            int exitCode,
            String output,
            Instant startedAt) {
        record(tenantId, releaseId, stage, succeeded, exitCode, output, false, startedAt, Instant.now());
    }

    /** 记录一条「跑了」的阶段（显式时间与截断位）。 */
    private void record(
            long tenantId,
            long releaseId,
            DeployStage stage,
            boolean succeeded,
            int exitCode,
            String output,
            boolean truncated,
            Instant startedAt,
            Instant finishedAt) {
        DeploymentStep step = succeeded
                ? DeploymentStep.succeeded(
                        tenantId, releaseId, stage, exitCode, output, truncated, startedAt, finishedAt)
                : DeploymentStep.failed(
                        tenantId, releaseId, stage, exitCode, output, truncated, startedAt, finishedAt);
        stepRepository.insert(step);
    }

    /**
     * 一次阶段尝试的结果。
     *
     * @param succeeded     是否成功
     * @param blocked       ⚠️ 是否被<strong>危险命令闸门</strong>拒（被拒不重试）
     * @param failureReason 失败原因（成功时为 {@code null}）
     */
    public record StageResult(boolean succeeded, boolean blocked, String failureReason) {
    }
}
