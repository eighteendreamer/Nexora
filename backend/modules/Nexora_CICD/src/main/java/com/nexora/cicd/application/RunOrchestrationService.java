package com.nexora.cicd.application;

import com.nexora.cicd.adapter.output.alert.CiNotificationAdapter;
import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.CiPipeline;
import com.nexora.cicd.domain.model.PipelineDefinition;
import com.nexora.cicd.domain.model.PipelineRun;
import com.nexora.cicd.domain.model.RunLogKind;
import com.nexora.cicd.domain.model.RunStatus;
import com.nexora.cicd.domain.model.TriggerKind;
import com.nexora.cicd.domain.repository.CiRunLogRepository;
import com.nexora.cicd.domain.repository.GitRepositoryRepository;
import com.nexora.cicd.domain.repository.PipelineRunRepository;
import com.nexora.cicd.domain.service.CommandAssembler;
import com.nexora.cicd.domain.service.LogSanitizer;
import com.nexora.cicd.infrastructure.CiSettings;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.server.api.CommandGateFacade;
import com.nexora.server.api.CommandOrigin;
import com.nexora.server.api.CommandOutcome;
import com.nexora.server.api.ServerExecutionFacade;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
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
 * 执行链的**唯一编排点**（{@code 01-module-design.md} D101——三种触发收敛到同一个入口）。
 *
 * <pre>
 * submit（触发端点 / webhook / 调度）
 *  ① 校验变量覆盖（同步 400——fail-fast 在提交前，不是执行线程里）
 *  ② pipeline 装载 + enabled 检查（三种触发共用）
 *  ③ 并发闸门 + ci_run 落库（唯一部分索引的条件插入——insert 内翻译 409）
 *  ④ 提交专用执行线程池 → 调用方立即 202
 * ═══ 执行线程（不占 HTTP 线程） ═══
 *  ⑤ markRunningIfPending（条件更新——被取消/被抢先则退出，不是报错）
 *  ⑥ 定义 = **修订快照**（RunContextLoader——run.revisionNo 直取当时的 YAML；D201）
 *  ⑦ stages 串行 → steps 串行，每步：
 *     a. 组装命令（变量 + 秘密解密 + 本次覆盖；POSIX 转义）
 *     b. **CommandGateFacade 判定**（CONFIRM 与 DENY 都拒——fail-closed，D102）
 *     c. ServerExecutionFacade.execute（同步；单步 timeout ≤600s）
 *     d. **先脱敏、后落库**（D105）——段截断至配置上限
 *     e. exitCode ≠ 0 → fail-fast（后续步骤没有段）
 *     f. 步间检查取消位（**重读 DB**——用户线程与执行线程不共享内存）
 *  ⑧ 终态落库 → **通知**（仅 FAILED——D110 修正后的 sendByEvent）
 * </pre>
 *
 * <h2>⚠️ 执行线程的「终态看门狗」（finally 兜底）</h2>
 * <p>执行线程里任何<strong>逃逸的异常</strong>都会让 run 永远停在 RUNNING（线程池会吞掉它）。
 * 因此 {@code execute} 用 {@code finally} 兜底：只要链没走完，就复查 run——
 * 仍是活跃态则落 FAILED（步名用「(internal-error)」哨兵）——**宁可标错步名，不可留僵尸 run**。
 *
 * <h2>⚠️ 协作类（本类只保留「编排」）</h2>
 * <p>{@link RunContextLoader}（定义快照 / 变量 / 秘密装载）与 {@link RunLogWriter}
 * （段编号 + 落库）从本类抽出——「唯一编排点」的语义是**链只有一条**，
 * 不是「所有代码都堆在一个类里」（500 行的文件长限制也是这条纪律的信号）。
 */
@Component("ciRunOrchestrationService")
public class RunOrchestrationService {

    private static final Logger log = LoggerFactory.getLogger(RunOrchestrationService.class);

    /** M10 门面的输出硬上限（4 MiB——透传；段级截断另由配置夹取）。 */
    private static final int MAX_OUTPUT_BYTES = 4 * 1024 * 1024;

    /** 内部错误哨兵步名（看门狗用——≤128 字符）。 */
    private static final String INTERNAL_ERROR_STEP = "(internal-error)";

    /** 命令组装器（无状态纯函数——静态共享）。 */
    private static final CommandAssembler ASSEMBLER = new CommandAssembler();

    private final PipelineRunRepository runRepository;

    private final CiRunLogRepository runLogRepository;

    private final GitRepositoryRepository repositoryRepository;

    private final PipelineQueryService pipelineQueryService;

    private final RunContextLoader contextLoader;

    private final CiWriteSupport writeSupport;

    private final CiNotificationAdapter notificationAdapter;

    private final CiSettings settings;

    private final ObjectProvider<ServerExecutionFacade> executionFacadeProvider;

    private final ObjectProvider<CommandGateFacade> commandGateProvider;

    private final ExecutorService executor;

    /**
     * 构造。
     *
     * @param runRepository            运行仓储
     * @param runLogRepository         日志仓储
     * @param repositoryRepository     仓库仓储（失败通知里的仓库名）
     * @param pipelineQueryService     流水线查询（404 语义）
     * @param contextLoader            执行上下文装载（定义快照 / 变量 / 秘密）
     * @param writeSupport             写支持（审计）
     * @param notificationAdapter      通知适配器（仅 FAILED）
     * @param settings                 配置
     * @param executionFacadeProvider  M10 执行门面（缺失 → 步骤失败）
     * @param commandGateProvider      M10 危险命令闸门（缺失 → 步骤失败——fail-closed）
     * @param executor                 专用执行线程池（{@code ciRunExecutor}）
     */
    public RunOrchestrationService(
            PipelineRunRepository runRepository,
            CiRunLogRepository runLogRepository,
            GitRepositoryRepository repositoryRepository,
            PipelineQueryService pipelineQueryService,
            RunContextLoader contextLoader,
            CiWriteSupport writeSupport,
            CiNotificationAdapter notificationAdapter,
            CiSettings settings,
            ObjectProvider<ServerExecutionFacade> executionFacadeProvider,
            ObjectProvider<CommandGateFacade> commandGateProvider,
            @Qualifier("ciRunExecutor") ExecutorService executor) {
        this.runRepository = runRepository;
        this.runLogRepository = runLogRepository;
        this.repositoryRepository = repositoryRepository;
        this.pipelineQueryService = pipelineQueryService;
        this.contextLoader = contextLoader;
        this.writeSupport = writeSupport;
        this.notificationAdapter = notificationAdapter;
        this.settings = settings;
        this.executionFacadeProvider = executionFacadeProvider;
        this.commandGateProvider = commandGateProvider;
        this.executor = executor;
    }

    // ────────────────────────── 触发入口（三种共用） ──────────────────────────

    /**
     * 提交一次运行（**三种触发的唯一入口**）。
     *
     * @param tenantId          租户
     * @param pipelineId        流水线
     * @param triggerKind       触发来源（四值——RETRY 由 {@link #retry} 使用）
     * @param triggeredBy       触发者（Manual = 操作者；webhook = {@code webhook:<repoId>}；
     *                          schedule = {@code scheduler}）
     * @param variablesOverride 本次注入覆盖（**只影响本次**——不落库、不进审计的值；可空）
     * @param retryOfRunId      重试链（非重试为 {@code null}）
     * @param now               时间
     * @return 运行标识
     * @throws NexoraException 流水线不存在（404）/ 已停用（409）/ 已有活跃 run（409）/
     *      覆盖值形状非法（400——**提交前同步拒绝**）
     */
    @Transactional
    public long submit(
            long tenantId,
            long pipelineId,
            TriggerKind triggerKind,
            String triggeredBy,
            Map<String, String> variablesOverride,
            Long retryOfRunId,
            Instant now) {
        // ① 覆盖值形状（与落库变量的规则完全一致——它会进 NX_VAR_ 前缀的命令文本）
        Map<String, String> override = RunContextLoader.validateOverride(variablesOverride);
        // ② pipeline 装载 + enabled 检查（三种触发共用——webhook 的停用在更外层静默）
        CiPipeline pipeline = pipelineQueryService.requireExisting(tenantId, pipelineId);
        if (!pipeline.isTriggerable()) {
            throw new NexoraException(CiErrorCode.CI_PIPELINE_DISABLED, "该流水线已停用（先启用再触发）");
        }
        // ③ 租户级并发帽（O-54 接线，2026-10-20）
        //
        // ⚠️ 与 D107 本体（uk_ci_run_active：同一 pipeline 至多 1 个活跃 run）**不是一回事**：
        //    那是**正确性防线**，这是**资源帽**（防一个租户把执行线程吃光）。
        // ⚠️ 计数与插入之间**有竞态**（两个请求同时看到 active = limit-1）—— 这是**有意的**：
        //    资源帽允许偶尔多一个，不需要为它加锁或唯一索引（加了反而让正常提交互斥）。
        //    真正必须「绝不多」的是 D107 本体，它由库层唯一索引保证。
        int tenantLimit = settings.maxConcurrentRuns(tenantId);
        long tenantActive = runRepository.countActiveByTenant(tenantId);
        if (tenantActive >= tenantLimit) {
            throw new NexoraException(
                    CiErrorCode.CI_RUN_TENANT_LIMIT,
                    "该租户已有 " + tenantActive + " 个运行中的 run（上限 " + tenantLimit
                            + "）—— 等它们结束再提交");
        }

        // ④ 落库（闸门冲突在仓储翻译成 CI_RUN_ALREADY_RUNNING）
        PipelineRun run = new PipelineRun(
                tenantId,
                pipeline.id(),
                pipeline.name().value(),
                pipeline.repositoryId(),
                pipeline.revisionNo(),
                pipeline.runnerServerId(),
                triggerKind,
                triggeredBy,
                retryOfRunId,
                now);
        PipelineRun persisted = runRepository.insert(run);
        // ⑤ 提交执行线程（HTTP 立即返回——D101）
        //
        // ⚠️⚠️ **必须在事务提交之后投递**（2026-10-14 集成测试实测的缺陷，非理论风险）：
        // 在 @Transactional 方法体里直接 `executor.execute` → 工作线程可能抢在**提交之前**
        // 跑到条件更新 `WHERE status='PENDING'`，而那一行对它的快照**尚不可见**
        // （PG 对「未提交 INSERT 的行」返回 **0 行**且**不阻塞**）→ 更新 0 行 → 静默退出
        // → **run 永远停在 PENDING**（触发返回 202 但永不执行）。详见 submitAfterCommit。
        submitAfterCommit(
                () -> {
                    // ⚠️ 执行线程没有 HTTP 的租户上下文（拦截器只作用于请求线程）——不绑定的话，
                    // 执行链里的审计（危险命令被拒）会落到「未解析租户」（tenant_id=0），
                    // 租户审计检索看不到这个安全事件（2026-10-13 实测；绑定 + 清理）。
                    TenantContext.set(String.valueOf(tenantId));
                    try {
                        execute(tenantId, persisted.id(), override);
                    } finally {
                        TenantContext.clear();
                    }
                });
        return persisted.id();
    }

    /**
     * 把执行任务投递到专用线程池 —— <strong>若当前有事务，则等它提交后再投递</strong>。
     *
     * <p>为什么必须这样：工作线程的第一个动作是<strong>条件更新 run 行</strong>
     * （{@code PENDING → RUNNING}），而它只能看见<strong>已提交</strong>的行——
     * 抢在提交前跑 = 更新 0 行 = 静默退出 = run 永远停在 PENDING。
     * <p>没有活动事务时（将来的非事务调用方）直接投递——此时不存在该问题。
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
    }

    /**
     * 请求取消（**尽力而为**——D106；只置位，执行线程在步间检查）。
     *
     * @param tenantId 租户
     * @param runId    运行
     * @param operator 操作者
     * @throws NexoraException 运行不存在（404）/ 已结束（409——对已 CANCELLED 是幂等 no-op）
     */
    @Transactional
    public void cancel(long tenantId, long runId, String operator) {
        PipelineRun run = requireRun(tenantId, runId);
        if (run.status() == RunStatus.CANCELLED) {
            return; // 幂等 no-op（04 §一 逐字）
        }
        run.requestCancel(); // 终态（SUCCEEDED/FAILED）在这里拒（409）
        if (!runRepository.markCancelRequested(tenantId, runId)) {
            // 竞态：置位前刚变终态——复查（若已 CANCELLED 视作成功；否则如实 409）
            PipelineRun fresh = requireRun(tenantId, runId);
            if (fresh.status() != RunStatus.CANCELLED) {
                throw new NexoraException(
                        CiErrorCode.CI_RUN_ALREADY_FINISHED, "该运行已结束（不能取消）");
            }
            return;
        }
        writeSupport.audit(
                runId, CiWriteSupport.ACTION_RUN_CANCELLED, false,
                "请求取消运行 #" + runId + "（" + run.pipelineNameSnapshot() + "）");
    }

    /**
     * 重试（**从头跑**——D7：新 run 引用原 run；不做「从失败点」的幂等假设）。
     *
     * @param tenantId  租户
     * @param runId     原运行
     * @param confirmed 二次确认（04 §一 的 11 处之一——缺 → 428）
     * @param operator  操作者
     * @param now       时间
     * @return 新运行标识
     * @throws NexoraException 原运行不存在（404）/ 新 run 被闸门拒（409）/ 缺确认（428）
     */
    @Transactional
    public long retry(long tenantId, long runId, Boolean confirmed, String operator, Instant now) {
        com.nexora.core.application.CommandSupport.requireConfirmed(confirmed, "重试运行");
        PipelineRun original = requireRun(tenantId, runId);
        long newRunId = submit(
                tenantId, original.pipelineId(), TriggerKind.RETRY, operator, Map.of(), runId, now);
        writeSupport.audit(
                newRunId, CiWriteSupport.ACTION_RUN_RETRIED, false,
                "重试运行 #" + runId + " → 新 run #" + newRunId + "（" + original.pipelineNameSnapshot() + "）");
        return newRunId;
    }

    // ────────────────────────── 执行线程 ──────────────────────────

    /** 执行链主体（在专用线程池里跑——**不占 HTTP 线程**）。 */
    private void execute(long tenantId, long runId, Map<String, String> override) {
        // ⑤ 条件更新：PENDING → RUNNING（0 行 = 已被取消/被抢先——干净退出）
        if (!runRepository.markRunningIfPending(tenantId, runId, Instant.now())) {
            return;
        }
        String currentStep = null;
        boolean finished = false;
        try {
            PipelineRun run = runRepository.findById(tenantId, runId).orElse(null);
            if (run == null) {
                log.error("运行 #{} 在启动后消失（租户 {}）——放弃执行", runId, tenantId);
                finished = true;
                return;
            }
            // ⑥ 定义 = 修订快照（D201——不是「现在的定义」）
            PipelineDefinition definition = contextLoader.loadDefinition(run).orElse(null);
            if (definition == null) {
                currentStep = "revision-" + run.revisionNo();
                failRun(run, currentStep, "定义修订 #" + run.revisionNo() + " 已不可用（无法回溯当时的定义）");
                finished = true;
                return;
            }
            // 注入面：变量（租户级 + pipeline 级 + 本次覆盖）、秘密（解密）
            Map<String, String> variables = contextLoader.loadVariables(tenantId, run.pipelineId(), override);
            Map<String, String> secrets;
            try {
                secrets = contextLoader.loadSecrets(tenantId, run.pipelineId());
            } catch (NexoraException decryptFailure) {
                currentStep = RunContextLoader.firstStepName(definition);
                failRun(run, currentStep, "秘密解密失败——" + decryptFailure.getMessage());
                finished = true;
                return;
            }

            RunLogWriter segments = new RunLogWriter(runLogRepository, tenantId, runId);
            segments.write(
                    RunLogKind.RUN_META, null,
                    "运行开始（pipeline=" + run.pipelineNameSnapshot() + "，修订 #" + run.revisionNo()
                            + "，执行器 #" + run.runnerServerId() + "）", false);

            for (PipelineDefinition.Stage stage : definition.stages()) {
                for (PipelineDefinition.Step step : stage.steps()) {
                    currentStep = step.name();
                    // f. 步间检查取消位（**重读 DB**——用户线程与执行线程不共享内存）
                    if (isCancelRequested(tenantId, runId)) {
                        segments.write(RunLogKind.RUN_META, null, "取消请求已记录——运行中止（后续步骤未执行）", false);
                        run.markCancelled(Instant.now());
                        runRepository.updateState(run);
                        finished = true;
                        return;
                    }
                    int timeoutSeconds = step.timeoutSeconds() != null
                            ? step.timeoutSeconds()
                            : settings.stepTimeoutSeconds(tenantId);

                    segments.write(RunLogKind.STEP_STARTED, step.name(), "步骤 " + step.name() + " 开始", false);

                    // a. 组装命令（POSIX 转义在组装器内）
                    String command = ASSEMBLER.assemble(step.run(), variables, secrets);

                    // b. 危险命令闸门（**CONFIRM 也拒**——触发可能无人，fail-closed）
                    CommandGateFacade gate = commandGateProvider.getIfAvailable();
                    if (gate == null) {
                        String text = "执行通道不可用（M10 模块缺失）——无法进行危险命令判定";
                        segments.write(RunLogKind.STEP_FINISHED, step.name(), "失败：" + text, false);
                        failRun(run, step.name(), text);
                        finished = true;
                        return;
                    }
                    CommandGateFacade.CommandGateDecision decision = gate.decide(command);
                    if (decision.verdict() != CommandGateFacade.GateVerdict.ALLOW) {
                        String text = "步骤被平台拒绝：命中危险命令规则 " + decision.ruleId()
                                + "（CI_STEP_DANGEROUS_COMMAND）——" + decision.reason()
                                + "；请改写或拆掉该步骤";
                        segments.write(RunLogKind.STEP_FINISHED, step.name(), text, false);
                        // 安全事件——**永远写审计**（D111）
                        writeSupport.audit(
                                runId, CiWriteSupport.ACTION_STEP_DANGEROUS_COMMAND, true,
                                "运行 #" + runId + " 步骤 " + step.name() + " 命中规则 " + decision.ruleId());
                        failRun(run, step.name(), text);
                        finished = true;
                        return;
                    }

                    // c. 执行（同步调用——单步 timeout ≤ 600s，由门面夹紧）
                    ServerExecutionFacade execution = executionFacadeProvider.getIfAvailable();
                    if (execution == null) {
                        String text = "执行通道不可用（M10 模块缺失）";
                        segments.write(RunLogKind.STEP_FINISHED, step.name(), "失败：" + text, false);
                        failRun(run, step.name(), text);
                        finished = true;
                        return;
                    }
                    CommandOutcome outcome;
                    try {
                        Optional<CommandOutcome> result = execution.execute(
                                tenantId,
                                run.runnerServerId(),
                                command,
                                Duration.ofSeconds(timeoutSeconds),
                                MAX_OUTPUT_BYTES,
                                run.triggeredBy(),
                                originOf(run));
                        if (result.isEmpty()) {
                            String text = "执行器服务器不存在（可能已被删除）";
                            segments.write(RunLogKind.STEP_FINISHED, step.name(), "失败：" + text, false);
                            failRun(run, step.name(), text);
                            finished = true;
                            return;
                        }
                        outcome = result.orElseThrow();
                    } catch (NexoraException channelError) {
                        String text = channelError.getMessage();
                        segments.write(RunLogKind.STEP_FINISHED, step.name(), "失败：" + text, false);
                        failRun(run, step.name(), text);
                        finished = true;
                        return;
                    }

                    // d. **先脱敏、后落库**（D105）+ 段级截断（配置上限）
                    String merged =
                            outcome.stdout() + (outcome.stderr().isEmpty() ? "" : "\n" + outcome.stderr());
                    String redacted = LogSanitizer.redact(merged, secrets.values());
                    int segmentMaxBytes = settings.logSegmentMaxKb(tenantId) * 1024;
                    String bounded = LogSanitizer.truncateUtf8(redacted, segmentMaxBytes);
                    boolean truncated = outcome.truncated() || bounded.length() < redacted.length();
                    segments.write(RunLogKind.STEP_OUTPUT, step.name(), bounded, truncated);

                    // e. exitCode ≠ 0 → fail-fast（后续步骤没有段——02 §4.2）
                    if (!outcome.succeeded()) {
                        String text = "退出码 " + outcome.exitCode();
                        segments.write(RunLogKind.STEP_FINISHED, step.name(), "失败：" + text, false);
                        failRun(run, step.name(), text);
                        finished = true;
                        return;
                    }
                    segments.write(
                            RunLogKind.STEP_FINISHED, step.name(),
                            "结束 · 退出码 0 · 超时上限 " + timeoutSeconds + "s", false);
                }
            }

            // ⑧ 成功终态 + 运行级 meta
            segments.write(RunLogKind.RUN_META, null, "运行成功（全部步骤 0 退出码）", false);
            run.markSucceeded(Instant.now());
            runRepository.updateState(run);
            finished = true;
        } finally {
            // 看门狗：链没走完而 run 还活跃（异常逃逸）→ 兜底落 FAILED，不留僵尸 run
            if (!finished) {
                watchdogFail(tenantId, runId, currentStep);
            }
        }
    }

    // ────────────────────────── 内部 ──────────────────────────

    /** 失败终态 + 通知（**先落终态、后通知**——06 的顺序纪律）。 */
    private void failRun(PipelineRun staleRun, String stepName, String metaText) {
        // 复取新鲜 run：执行线程与用户线程不共享内存——用最新的 cancelRequested 落终态
        PipelineRun run = runRepository.findById(staleRun.tenantId(), staleRun.id()).orElse(staleRun);
        if (run.isTerminal()) {
            return; // 已被取消等——终态不覆盖（取消优先于失败）
        }
        Instant now = Instant.now();
        run.markFailed(stepName, now);
        runRepository.updateState(run);
        // 失败通知（仅 FAILED；载荷禁令：不含命令原文与日志内容）
        String repositoryName = repositoryRepository
                .findById(run.tenantId(), run.repositoryId())
                .map(repository -> repository.name().value())
                .orElse(null);
        notificationAdapter.notifyRunFailed(
                run.tenantId(), run.pipelineNameSnapshot(), repositoryName, run.id(), stepName, now);
    }

    /** 看门狗兜底（异常逃逸时的最后防线）。 */
    private void watchdogFail(long tenantId, long runId, String currentStep) {
        try {
            PipelineRun fresh = runRepository.findById(tenantId, runId).orElse(null);
            if (fresh == null || fresh.isTerminal()) {
                return;
            }
            log.error(
                    "运行 #{} 的执行线程异常逃逸（步 {}）——看门狗落 FAILED（租户 {}）",
                    runId, currentStep, tenantId);
            failRun(fresh, currentStep == null ? INTERNAL_ERROR_STEP : currentStep, "内部错误——请查看平台日志");
        } catch (NexoraException fallbackFailure) {
            log.error("看门狗落 FAILED 失败（运行 #{}，租户 {}）", runId, tenantId, fallbackFailure);
        }
    }

    private boolean isCancelRequested(long tenantId, long runId) {
        return runRepository.findById(tenantId, runId).map(PipelineRun::cancelRequested).orElse(false);
    }

    private PipelineRun requireRun(long tenantId, long runId) {
        return runRepository
                .findById(tenantId, runId)
                .orElseThrow(() -> new NexoraException(CiErrorCode.CI_RUN_NOT_FOUND, "运行记录不存在"));
    }

    /** 留痕分级：webhook/schedule → SCHEDULER（不写审计）；其余 → USER（D111 的建议默认）。 */
    private static CommandOrigin originOf(PipelineRun run) {
        return run.triggerKind() == TriggerKind.WEBHOOK || run.triggerKind() == TriggerKind.SCHEDULE
                ? CommandOrigin.SCHEDULER
                : CommandOrigin.USER;
    }
}
