package com.nexora.cicd;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.AbstractIntegrationTest;
import com.nexora.cicd.application.CiWriteSupport;
import com.nexora.cicd.application.RunOrchestrationService;
import com.nexora.cicd.application.TriggerService;
import com.nexora.cicd.application.command.TriggerRunCommand;
import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.BranchName;
import com.nexora.cicd.domain.model.CiPipeline;
import com.nexora.cicd.domain.model.CiSecret;
import com.nexora.cicd.domain.model.CiVariable;
import com.nexora.cicd.domain.model.CronExpression;
import com.nexora.cicd.domain.model.GitProviderKind;
import com.nexora.cicd.domain.model.GitRepository;
import com.nexora.cicd.domain.model.PipelineName;
import com.nexora.cicd.domain.model.PipelineRevision;
import com.nexora.cicd.domain.model.PipelineRun;
import com.nexora.cicd.domain.model.PipelineTriggers;
import com.nexora.cicd.domain.model.RepoUrl;
import com.nexora.cicd.domain.model.RepositoryName;
import com.nexora.cicd.domain.model.RunLogKind;
import com.nexora.cicd.domain.model.RunLogSegment;
import com.nexora.cicd.domain.model.RunStatus;
import com.nexora.cicd.domain.model.SecretKey;
import com.nexora.cicd.domain.model.TriggerKind;
import com.nexora.cicd.domain.model.VariableKey;
import com.nexora.cicd.domain.model.VariableValue;
import com.nexora.cicd.domain.model.WebhookToken;
import com.nexora.cicd.domain.repository.CiPipelineRepository;
import com.nexora.cicd.domain.repository.CiRunLogRepository;
import com.nexora.cicd.domain.repository.CiSecretRepository;
import com.nexora.cicd.domain.repository.CiVariableRepository;
import com.nexora.cicd.domain.repository.GitRepositoryRepository;
import com.nexora.cicd.domain.repository.PipelineRevisionRepository;
import com.nexora.cicd.domain.repository.PipelineRunRepository;
import com.nexora.cicd.infrastructure.CiConfigKeys;
import com.nexora.cicd.infrastructure.CiHousekeepingTask;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.config.ResolvedConfig;
import com.nexora.core.security.secret.SecretCipher;
import com.nexora.core.tenant.TenantContext;
import com.nexora.notification.api.EventSendResult;
import com.nexora.notification.api.NotificationFacade;
import com.nexora.server.api.CommandOrigin;
import com.nexora.server.api.CommandOutcome;
import com.nexora.server.api.ServerExecutionFacade;
import com.nexora.server.domain.ServerErrorCode;
import com.nexora.system.api.SystemConfigFacade;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * M14 执行链集成测试（{@code 09-test-plan.md} §4.2 —— 用例 1201–1240 的核心落点）。
 *
 * <h2>⚠️⚠️ 它验证的是单测证明不了的事：<u>调用门面时传了什么 + 拿到结果后做了什么</u></h2>
 * <p>真通道（SSH 传输）的正确性是 M10 已交付并已测的范围——本测试把
 * {@link ServerExecutionFacade} 换成<strong>可编排替身</strong>（照 M13
 * {@code LogIngestIntegrationTest} 的 {@code @Primary} 桩手法），可以脚本化
 * 退出码 / 502 / 504 / 大输出 / <strong>阻塞</strong>（取消用例需要它）。
 *
 * <h2>⚠️ 三件真事（不桩）</h2>
 * <ul>
 *   <li><strong>CommandPolicy 与 CommandGateFacade 用真 bean</strong>——「CONFIRM 也拒」
 *       是被测语义的一部分（09 §2.4；1209–1211 用真实危险命令命中真实规则）；</li>
 *   <li><strong>SecretCipher 用真 bean</strong>——秘密的加解密往返；</li>
 *   <li><strong>审计查真库</strong>（{@code audit.audit_log}）——顺带钉死「执行线程要有租户上下文」
 *       （实测缺陷：不绑定则安全事件落到未解析租户 0——见 {@code RunOrchestrationService} 的修复注释）。</li>
 * </ul>
 *
 * <h2>⚠️ 两条纪律</h2>
 * <ul>
 *   <li><strong>轮询等终态</strong>（执行线程异步；超时上限 30s，失败时打印现场——
 *       不 sleep 猜固定时长）；</li>
 *   <li><strong>每个用例独立 pipeline</strong>（并发闸门互不干扰）+ 替身按用例重置
 *       （共享 bean——M13 实测过的「调用记录跨用例」假红）。</li>
 * </ul>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Import(CicdOrchestrationIntegrationTest.StubFacadeConfig.class)
@DisplayName("M14 执行链（09 §4.2 —— 门面替身 + 轮询终态）")
class CicdOrchestrationIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT = 9_981_001L;

    private static final long OTHER_TENANT = 9_981_002L;

    private static final long RUNNER = 7_700_101L;

    private static final long RUNNER_B = 7_700_102L;

    /**
     * 夹具时间戳（**类加载时刻**——不是固定日期）。
     *
     * <p>⚠️ 保留期用例的 cutoff 以 {@code now} 计算：固定日期会随日历漂移
     * （「刚建的修订」在几天后跑测试时会被当成超期删掉——夹具脆弱性）。
     */
    private static final Instant AT = Instant.now();

    /** 一步流水线（步名 s1）。 */
    private static final String 一步YAML =
            "stages:\n"
                    + "  - name: build\n"
                    + "    steps:\n"
                    + "      - name: s1\n"
                    + "        run: echo hi\n";

    /** 两步流水线（compile → package）。 */
    private static final String 两步YAML =
            "stages:\n"
                    + "  - name: build\n"
                    + "    steps:\n"
                    + "      - name: compile\n"
                    + "        run: make build\n"
                    + "      - name: package\n"
                    + "        run: make package\n";

    /** 三步流水线（build → test → deploy）。 */
    private static final String 三步YAML =
            "stages:\n"
                    + "  - name: build\n"
                    + "    steps:\n"
                    + "      - name: build\n"
                    + "        run: make build\n"
                    + "      - name: test\n"
                    + "        run: make test\n"
                    + "      - name: deploy\n"
                    + "        run: make deploy\n";

    // ────────────────────────── 替身 ──────────────────────────

    /**
     * 可编排的执行门面替身（记录「传了什么」+ 按脚本「返回什么」+ 可阻塞）。
     */
    static class ScriptedExecutionStub implements ServerExecutionFacade {

        /** 一次调用的完整参数记录（精确断言的对象）。 */
        record Call(
                long tenantId,
                long serverId,
                String command,
                Duration timeout,
                int maxOutputBytes,
                String operator,
                CommandOrigin origin) {
        }

        /** 按调用顺序的脚本：元素 = {@code Optional<CommandOutcome>} 或 {@code RuntimeException}。 */
        private final Queue<Object> script = new ConcurrentLinkedQueue<>();

        private final List<Call> calls = new CopyOnWriteArrayList<>();

        /** 非空时：execute 先 countDown 再 await（阻塞用例——取消 / 线程池饱和）。 */
        private volatile CountDownLatch entered;

        private volatile CountDownLatch release;

        void reset() {
            script.clear();
            calls.clear();
            entered = null;
            release = null;
        }

        void enqueue(Object response) {
            script.add(response);
        }

        void blockWith(CountDownLatch enteredLatch, CountDownLatch releaseLatch) {
            this.entered = enteredLatch;
            this.release = releaseLatch;
        }

        List<Call> calls() {
            return List.copyOf(calls);
        }

        List<Call> callsForServer(long serverId) {
            return calls.stream().filter(call -> call.serverId() == serverId).toList();
        }

        @Override
        public Optional<CommandOutcome> execute(
                long tenantId,
                long serverId,
                String command,
                Duration timeout,
                int maxOutputBytes,
                String operator,
                CommandOrigin origin) {
            calls.add(new Call(tenantId, serverId, command, timeout, maxOutputBytes, operator, origin));
            CountDownLatch enteredLatch = entered;
            if (enteredLatch != null) {
                enteredLatch.countDown();
            }
            CountDownLatch releaseLatch = release;
            if (releaseLatch != null) {
                try {
                    if (!releaseLatch.await(30, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("替身等待释放超时（30s）——测试夹具缺陷");
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("替身被中断", interrupted);
                }
            }
            Object next = script.poll();
            if (next instanceof RuntimeException failure) {
                throw failure;
            }
            // 脚本耗尽 → 成功（空输出）。理由：扫描类用例可能触发本用例之外的 run
            // （调度扫描遍历全库）——「忘记入队」由各用例的精确断言兜住，不用失败语义兜。
            if (next == null) {
                return Optional.of(new CommandOutcome(0, "", "", false));
            }
            @SuppressWarnings("unchecked")
            Optional<CommandOutcome> outcome = (Optional<CommandOutcome>) next;
            return outcome;
        }
    }

    /** 测试配置：桩替换真门面（{@code @Primary}——照 M13 的手法）。 */
    @TestConfiguration
    static class StubFacadeConfig {

        /**
         * @return 桩门面
         */
        @Bean
        @Primary
        ScriptedExecutionStub stubServerExecutionFacade() {
            return new ScriptedExecutionStub();
        }
    }

    @Autowired
    private ScriptedExecutionStub stub;

    @Autowired
    private RunOrchestrationService orchestration;

    @Autowired
    private TriggerService triggerService;

    @Autowired
    private CiHousekeepingTask housekeeping;

    @Autowired
    private GitRepositoryRepository repositoryRepository;

    @Autowired
    private CiPipelineRepository pipelineRepository;

    @Autowired
    private PipelineRevisionRepository revisionRepository;

    @Autowired
    private CiVariableRepository variableRepository;

    @Autowired
    private CiSecretRepository secretRepository;

    @Autowired
    private PipelineRunRepository runRepository;

    @Autowired
    private CiRunLogRepository runLogRepository;

    @Autowired
    private SecretCipher secretCipher;

    @Autowired
    private JdbcTemplate jdbc;

    /** M20 通知门面：验证「失败通知」的变量精确断言（1298–1300）。 */
    @MockitoBean
    private NotificationFacade notificationFacade;

    /** M04 配置门面：固定缺省值（保留期用例单独覆盖——1238–1240）。 */
    @MockitoBean
    private SystemConfigFacade systemConfigFacade;

    @BeforeEach
    void 准备() {
        stub.reset();
        // 生产里 HTTP 线程总有租户上下文（拦截器绑定）；集成测试直接调服务——
        // 显式绑定以还原「谁在触发」的语境（审计的 tenant_id 依赖它）。
        TenantContext.set(String.valueOf(TENANT));
        when(notificationFacade.sendByEvent(anyLong(), anyString(), anyMap()))
                .thenReturn(new EventSendResult(EventSendResult.Status.NO_WORKFLOW, 0, 0, 0, List.of()));
    }

    @AfterEach
    void 清理() {
        TenantContext.clear();
        for (long tenant : new long[] {TENANT, OTHER_TENANT}) {
            jdbc.update("DELETE FROM devops.ci_run_log WHERE tenant_id = ?", tenant);
            jdbc.update("DELETE FROM devops.ci_run WHERE tenant_id = ?", tenant);
            jdbc.update("DELETE FROM devops.ci_pipeline_revision WHERE tenant_id = ?", tenant);
            jdbc.update("DELETE FROM devops.ci_pipeline WHERE tenant_id = ?", tenant);
            jdbc.update("DELETE FROM devops.ci_variable WHERE tenant_id = ?", tenant);
            jdbc.update("DELETE FROM devops.ci_secret WHERE tenant_id = ?", tenant);
            jdbc.update("DELETE FROM devops.ci_repository WHERE tenant_id = ?", tenant);
        }
        // 审计走真库（core→audit schema 的分区表）；tenant 0 = 修复前的「未解析租户」残留。
        jdbc.update(
                "DELETE FROM audit.audit_log WHERE action LIKE 'ci.%' AND tenant_id IN (?, ?, 0)",
                TENANT, OTHER_TENANT);
    }

    // ────────────────────────── §4.2 正常链与步进 ──────────────────────────

    @Nested
    @DisplayName("正常链与步进（1201–1212）")
    class 正常链 {

        @Test
        @DisplayName("⚠️ 正常链：精确命令文本 + 全步成功 + 段序（1201–1204）")
        void 正常链() {
            long repo = 建仓库(TENANT, "正常仓库");
            long pipeline = 建流水线(TENANT, repo, "正常线", 两步YAML);
            变量(TENANT, null, "BRANCH", "main");
            变量(TENANT, pipeline, "TARGET", "release");
            秘密(TENANT, null, "TOKEN", "super-secret-123");

            stub.enqueue(Optional.of(new CommandOutcome(0, "one", "", false)));
            stub.enqueue(Optional.of(new CommandOutcome(0, "two", "", false)));

            long runId = orchestration.submit(
                    TENANT, pipeline, TriggerKind.MANUAL, "alice",
                    Map.of("EXTRA", "x"), null, Instant.now());
            PipelineRun run = 等终态(TENANT, runId);

            assertThat(run.status()).isEqualTo(RunStatus.SUCCEEDED);
            assertThat(run.startedAt()).isNotNull();
            assertThat(run.finishedAt()).isNotNull();
            assertThat(run.failedStepName()).isNull();
            assertThat(run.triggerKind()).isEqualTo(TriggerKind.MANUAL);
            assertThat(run.triggeredBy()).isEqualTo("alice");
            assertThat(run.revisionNo()).isEqualTo(1);

            // ⚠️ 门面收到的**精确命令文本**：变量（租户级 + pipeline 级 + 本次覆盖）按键排序
            // → 秘密在后（NX_SECRET_）→ 脚本原文；值全部 POSIX 单引号
            String 前缀 = "export NX_VAR_BRANCH='main'; export NX_VAR_EXTRA='x';"
                    + " export NX_VAR_TARGET='release'; export NX_SECRET_TOKEN='super-secret-123'; ";
            List<ScriptedExecutionStub.Call> calls = stub.calls();
            assertThat(calls).hasSize(2);
            assertThat(calls.get(0).command()).isEqualTo(前缀 + "make build");
            assertThat(calls.get(1).command()).isEqualTo(前缀 + "make package");
            assertThat(calls.get(0).tenantId()).isEqualTo(TENANT);
            assertThat(calls.get(0).serverId()).isEqualTo(RUNNER);
            assertThat(calls.get(0).timeout()).isEqualTo(Duration.ofSeconds(600));
            assertThat(calls.get(0).maxOutputBytes()).isEqualTo(4 * 1024 * 1024);
            assertThat(calls.get(0).operator()).isEqualTo("alice");
            assertThat(calls.get(0).origin()).isEqualTo(CommandOrigin.USER);

            // 段：RUN_META + 每步三条 + 收尾 RUN_META；seq 从 1 连续唯一（1220）
            List<RunLogSegment> segments = 段(TENANT, runId);
            assertThat(segments).extracting(RunLogSegment::kind).containsExactly(
                    RunLogKind.RUN_META,
                    RunLogKind.STEP_STARTED, RunLogKind.STEP_OUTPUT, RunLogKind.STEP_FINISHED,
                    RunLogKind.STEP_STARTED, RunLogKind.STEP_OUTPUT, RunLogKind.STEP_FINISHED,
                    RunLogKind.RUN_META);
            assertThat(segments).extracting(RunLogSegment::seq).containsExactly(1, 2, 3, 4, 5, 6, 7, 8);
            assertThat(segments.get(0).payload()).contains("运行开始");
            assertThat(segments.get(0).stepName()).isNull();
            assertThat(segments.get(1).stepName()).isEqualTo("compile");
            assertThat(segments.get(2).payload()).isEqualTo("one");
            assertThat(segments.get(3).payload()).contains("退出码 0");
            assertThat(segments.get(4).stepName()).isEqualTo("package");
            assertThat(segments.get(5).stepName()).isEqualTo("package");
            assertThat(segments.get(5).payload()).isEqualTo("two");
            assertThat(segments.get(6).payload()).contains("退出码 0");
            assertThat(segments.get(7).payload()).contains("运行成功");

            // 成功 → 不发失败通知（1298–1300 的对照）
            verify(notificationFacade, org.mockito.Mockito.never())
                    .sendByEvent(anyLong(), anyString(), anyMap());
        }

        @Test
        @DisplayName("⚠️ fail-fast：第 2 步失败 → 第 3 步无段 + 失败通知变量精确（1205–1208 + 1298）")
        void failFast与失败通知() {
            long repo = 建仓库(TENANT, "三仓库");
            long pipeline = 建流水线(TENANT, repo, "三线", 三步YAML);
            stub.enqueue(Optional.of(new CommandOutcome(0, "ok", "", false)));
            stub.enqueue(Optional.of(new CommandOutcome(2, "partial", "boom", false)));

            long runId = orchestration.submit(
                    TENANT, pipeline, TriggerKind.MANUAL, "alice", null, null, Instant.now());
            PipelineRun run = 等终态(TENANT, runId);

            assertThat(run.status()).isEqualTo(RunStatus.FAILED);
            assertThat(run.failedStepName()).isEqualTo("test");
            assertThat(stub.calls()).hasSize(2); // deploy 从未被调用

            List<RunLogSegment> segments = 段(TENANT, runId);
            assertThat(segments).noneMatch(segment -> "deploy".equals(segment.stepName()));
            RunLogSegment 末段 = segments.get(segments.size() - 1);
            assertThat(末段.kind()).isEqualTo(RunLogKind.STEP_FINISHED);
            assertThat(末段.stepName()).isEqualTo("test");
            assertThat(末段.payload()).isEqualTo("失败：退出码 2");
            // 输出段：stdout + \n + stderr 合并
            assertThat(segments)
                    .filteredOn(segment -> segment.kind() == RunLogKind.STEP_OUTPUT
                            && "test".equals(segment.stepName()))
                    .singleElement()
                    .satisfies(segment -> assertThat(segment.payload()).isEqualTo("partial\nboom"));

            // 失败通知：变量**精确**（06 的载荷禁令——不含命令原文与日志内容）
            @SuppressWarnings("unchecked")
            ArgumentCaptor<Map<String, String>> captor = ArgumentCaptor.forClass(Map.class);
            verify(notificationFacade).sendByEvent(eq(TENANT), eq("ci.run.failed"), captor.capture());
            Map<String, String> variables = captor.getValue();
            assertThat(variables)
                    .containsOnlyKeys("pipelineName", "repositoryName", "runId", "failedStepName", "failedAt");
            assertThat(variables.get("pipelineName")).isEqualTo("三线");
            assertThat(variables.get("repositoryName")).isEqualTo("三仓库");
            assertThat(variables.get("runId")).isEqualTo(String.valueOf(runId));
            assertThat(variables.get("failedStepName")).isEqualTo("test");
            assertThat(variables.get("failedAt")).isNotBlank();
        }

        @Test
        @DisplayName("⚠️ 闸门 CONFIRM 也拒（真实策略）：步骤 FAILED + 不调执行门面 + 高危审计（1209–1211）")
        void 闸门命中CONFIRM也拒() {
            long repo = 建仓库(TENANT, "闸门仓库");
            long pipeline = 建流水线(TENANT, repo, "闸门线",
                    "stages:\n"
                            + "  - name: cleanup\n"
                            + "    steps:\n"
                            + "      - name: purge\n"
                            + "        run: rm -rf /tmp/nexora-ci-build\n");

            long runId = orchestration.submit(
                    TENANT, pipeline, TriggerKind.MANUAL, "alice", null, null, Instant.now());
            PipelineRun run = 等终态(TENANT, runId);

            assertThat(run.status()).isEqualTo(RunStatus.FAILED);
            assertThat(run.failedStepName()).isEqualTo("purge");
            // ⚠️⚠️ 触发可能无人（webhook）——预判是**唯一闸门**：CONFIRM 也拒，且**不调执行门面**
            assertThat(stub.calls()).isEmpty();

            assertThat(段(TENANT, runId))
                    .filteredOn(segment -> segment.kind() == RunLogKind.STEP_FINISHED)
                    .singleElement()
                    .satisfies(segment -> assertThat(segment.payload())
                            .contains("命中危险命令规则 RM_RECURSIVE_ROOT")
                            .contains("CI_STEP_DANGEROUS_COMMAND"));

            // 安全事件：**永远写审计**（D111）——查真库 + 租户必须是 run 的租户
            assertThat(审计行(CiWriteSupport.ACTION_STEP_DANGEROUS_COMMAND, runId))
                    .singleElement()
                    .satisfies(row -> {
                        assertThat(row.get("tenant_id")).isEqualTo(TENANT);
                        assertThat(row.get("high_risk")).isEqualTo(true);
                        assertThat(row.get("resource_type")).isEqualTo("ci");
                    });
        }

        @Test
        @DisplayName("门面内判兜底：替身抛 403 → 按「被拒」呈现 + 不重复写安全审计（1212）")
        void 门面内判兜底() {
            long repo = 建仓库(TENANT, "兜底仓库");
            long pipeline = 建流水线(TENANT, repo, "兜底线", 一步YAML);
            stub.enqueue(new NexoraException(
                    ErrorCode.FORBIDDEN, "命令被平台拒绝（危险命令规则 RM_RECURSIVE_ROOT）"));

            long runId = triggerService.triggerManual(
                    TENANT, new TriggerRunCommand(pipeline, Map.of(), true), "alice", Instant.now());
            PipelineRun run = 等终态(TENANT, runId);

            assertThat(run.status()).isEqualTo(RunStatus.FAILED);
            assertThat(段(TENANT, runId))
                    .filteredOn(segment -> segment.kind() == RunLogKind.STEP_FINISHED)
                    .singleElement()
                    .satisfies(segment -> assertThat(segment.payload())
                            .isEqualTo("失败：命令被平台拒绝（危险命令规则 RM_RECURSIVE_ROOT）"));

            // 触发写了一条审计（ci.run.triggered）；通道侧被拒**不写**危险命令审计
            // （那是平台预判的专属——「被拒步骤永远写审计」指第一层）
            assertThat(审计行(CiWriteSupport.ACTION_RUN_TRIGGERED, runId)).hasSize(1);
            assertThat(审计行(CiWriteSupport.ACTION_STEP_DANGEROUS_COMMAND, runId)).isEmpty();
        }
    }

    // ────────────────────────── §4.2 通道异常与脱敏 ──────────────────────────

    @Nested
    @DisplayName("通道异常与写侧脱敏（1213–1219）")
    class 通道与脱敏 {

        @Test
        @DisplayName("通道异常分类：502 / 504 / 服务器不存在 → 三种文案 + 不写安全审计（1213–1215）")
        void 通道异常分类() {
            long repo = 建仓库(TENANT, "通道仓库");
            long 线502 = 建流水线(TENANT, repo, "通道线一", 一步YAML);
            long 线504 = 建流水线(TENANT, repo, "通道线二", 一步YAML);
            long 线不存在 = 建流水线(TENANT, repo, "通道线三", 一步YAML);

            stub.enqueue(new NexoraException(ServerErrorCode.SERVER_UNREACHABLE, "服务器不可达"));
            long run502 = orchestration.submit(
                    TENANT, 线502, TriggerKind.MANUAL, "alice", null, null, Instant.now());
            assertThat(等终态(TENANT, run502).status()).isEqualTo(RunStatus.FAILED);
            assertThat(步失败文案(TENANT, run502)).contains("服务器不可达");

            stub.enqueue(new NexoraException(ServerErrorCode.SERVER_COMMAND_TIMEOUT, "命令执行超时"));
            long run504 = orchestration.submit(
                    TENANT, 线504, TriggerKind.MANUAL, "alice", null, null, Instant.now());
            assertThat(等终态(TENANT, run504).status()).isEqualTo(RunStatus.FAILED);
            assertThat(步失败文案(TENANT, run504)).contains("命令执行超时");

            // ⚠️ Optional.empty = 服务器不存在（≠ 成功——09 坑 2）
            stub.enqueue(Optional.empty());
            long run不存在 = orchestration.submit(
                    TENANT, 线不存在, TriggerKind.MANUAL, "alice", null, null, Instant.now());
            assertThat(等终态(TENANT, run不存在).status()).isEqualTo(RunStatus.FAILED);
            assertThat(步失败文案(TENANT, run不存在)).contains("执行器服务器不存在");

            // 通道失败**不写**危险命令审计（「被拒步骤永远写审计」只指平台预判那一层）
            for (long runId : new long[] {run502, run504, run不存在}) {
                assertThat(审计行(CiWriteSupport.ACTION_STEP_DANGEROUS_COMMAND, runId)).isEmpty();
            }
        }

        @Test
        @DisplayName("⚠️ 写侧脱敏：秘密进库为 ***、变量不脱敏（直查库——1216–1219）")
        void 写侧脱敏() {
            long repo = 建仓库(TENANT, "脱敏仓库");
            long pipeline = 建流水线(TENANT, repo, "脱敏线", 一步YAML);
            变量(TENANT, null, "GREETING", "visible-value");
            秘密(TENANT, null, "TOKEN", "super-secret-123");

            stub.enqueue(Optional.of(new CommandOutcome(
                    0, "token=super-secret-123 var=visible-value", "", false)));
            long runId = orchestration.submit(
                    TENANT, pipeline, TriggerKind.MANUAL, "alice", null, null, Instant.now());
            等终态(TENANT, runId);

            String payload = jdbc.queryForObject(
                    "SELECT payload FROM devops.ci_run_log"
                            + " WHERE tenant_id = ? AND run_id = ? AND kind = 'STEP_OUTPUT'",
                    String.class, TENANT, runId);
            // ⚠️ 唯一能证明「先脱敏、后落库」的方式：直查库（D105 在写侧）
            assertThat(payload).isEqualTo("token=*** var=visible-value");
            assertThat(payload).doesNotContain("super-secret-123");
        }

        @Test
        @DisplayName("大输出切段：truncated=true 且段长按配置夹取（1220–1223）")
        void 大输出切段() {
            long repo = 建仓库(TENANT, "大输出仓库");
            long pipeline = 建流水线(TENANT, repo, "大输出线", 一步YAML);
            stub.enqueue(Optional.of(new CommandOutcome(0, "x".repeat(300 * 1024), "", false)));

            long runId = orchestration.submit(
                    TENANT, pipeline, TriggerKind.MANUAL, "alice", null, null, Instant.now());
            等终态(TENANT, runId);

            Map<String, Object> row = jdbc.queryForMap(
                    "SELECT payload, truncated FROM devops.ci_run_log"
                            + " WHERE tenant_id = ? AND run_id = ? AND kind = 'STEP_OUTPUT'",
                    TENANT, runId);
            assertThat(row.get("truncated")).isEqualTo(true);
            assertThat((String) row.get("payload")).hasSize(256 * 1024); // 缺省 256KB
        }
    }

    // ────────────────────────── §4.2 取消与重试 ──────────────────────────

    @Nested
    @DisplayName("取消与重试（1224–1230）")
    class 取消与重试 {

        @Test
        @DisplayName("⚠️ 取消（E5）：执行中 cancel → 当前步跑完、后续 SKIPPED、终态 CANCELLED（1224–1226）")
        void 取消运行中() throws Exception {
            long repo = 建仓库(TENANT, "取消仓库");
            long pipeline = 建流水线(TENANT, repo, "取消线", 两步YAML);
            CountDownLatch entered = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            stub.blockWith(entered, release);
            stub.enqueue(Optional.of(new CommandOutcome(0, "first", "", false)));

            long runId = orchestration.submit(
                    TENANT, pipeline, TriggerKind.MANUAL, "alice", null, null, Instant.now());
            try {
                assertThat(entered.await(15, TimeUnit.SECONDS)).isTrue();
                // 替身正在执行第一步 → 取消只置位（D106：**进行中的一步跑完才停**）
                orchestration.cancel(TENANT, runId, "bob");
                PipelineRun 执行中 = 查运行(TENANT, runId);
                assertThat(执行中.status()).isEqualTo(RunStatus.RUNNING);
                assertThat(执行中.cancelRequested()).isTrue();
            } finally {
                release.countDown();
            }
            PipelineRun run = 等终态(TENANT, runId);

            assertThat(run.status()).isEqualTo(RunStatus.CANCELLED);
            assertThat(run.startedAt()).isNotNull();
            assertThat(run.finishedAt()).isNotNull();
            assertThat(run.failedStepName()).isNull();

            List<RunLogSegment> segments = 段(TENANT, runId);
            assertThat(segments).noneMatch(segment -> "package".equals(segment.stepName()));
            assertThat(segments)
                    .filteredOn(segment -> segment.kind() == RunLogKind.STEP_FINISHED)
                    .singleElement()
                    .satisfies(segment -> assertThat(segment.payload()).contains("退出码 0"));
            assertThat(segments)
                    .filteredOn(segment -> segment.kind() == RunLogKind.RUN_META)
                    .extracting(RunLogSegment::payload)
                    .anySatisfy(payload -> assertThat(payload).contains("取消请求已记录"));

            // 幂等：对已 CANCELLED 再取消 → no-op（不再写审计）
            orchestration.cancel(TENANT, runId, "bob");
            assertThat(审计行(CiWriteSupport.ACTION_RUN_CANCELLED, runId)).hasSize(1);
        }

        @Test
        @DisplayName("⚠️ 取消 PENDING：未启动即停——0 次门面调用、无步骤段（1227）")
        void 取消待运行() throws Exception {
            // ⚠️ 本用例要造「池 4 线程全被占满 + 第 5 条只能排队（PENDING）」，
            //    而**租户并发运行上限默认是 3**（`CI_RUN_TENANT_LIMIT`，实现期补的限制）——
            //    不放开上限，第 4 条 submit 就会被 409 拒掉，用例连 PENDING 都走不到。
            //    → 只在本用例把上限抬到 10（**保留原意图**：测的是排队与取消置位，不是上限本身）。
            when(systemConfigFacade.findInt(eq(TENANT), eq(CiConfigKeys.RUN_MAX_CONCURRENT)))
                    .thenReturn(Optional.of(ResolvedConfig.ofTenant(10, TENANT)));
            long repo = 建仓库(TENANT, "排队仓库");
            long[] 占位 = new long[4];
            for (int index = 0; index < 占位.length; index++) {
                占位[index] = 建流水线(TENANT, repo, "占位线" + index, 一步YAML);
            }
            long 排队线 = 建流水线(TENANT, repo, "排队线", 一步YAML, 手动(), RUNNER_B);

            CountDownLatch entered = new CountDownLatch(占位.length);
            CountDownLatch release = new CountDownLatch(1);
            stub.blockWith(entered, release);
            for (int index = 0; index < 占位.length; index++) {
                stub.enqueue(Optional.of(new CommandOutcome(0, "占位完成", "", false)));
            }

            List<Long> 占位Run = new ArrayList<>();
            for (long pipeline : 占位) {
                占位Run.add(orchestration.submit(
                        TENANT, pipeline, TriggerKind.MANUAL, "alice", null, null, Instant.now()));
            }
            // 池 = 4 线程全被阻塞 → 第 5 条只能排队（PENDING）
            long 排队Run = orchestration.submit(
                    TENANT, 排队线, TriggerKind.MANUAL, "alice", null, null, Instant.now());
            try {
                assertThat(entered.await(20, TimeUnit.SECONDS)).isTrue();
                assertThat(查运行(TENANT, 排队Run).status()).isEqualTo(RunStatus.PENDING);
                orchestration.cancel(TENANT, 排队Run, "bob");
                // 取消只置位——PENDING 的 DB 状态不变（CANCELLED 由执行线程在步间落）
                assertThat(jdbc.queryForObject(
                                "SELECT status FROM devops.ci_run WHERE tenant_id = ? AND id = ?",
                                String.class, TENANT, 排队Run))
                        .isEqualTo("PENDING");
            } finally {
                release.countDown();
            }

            for (long runId : 占位Run) {
                assertThat(等终态(TENANT, runId).status()).isEqualTo(RunStatus.SUCCEEDED);
            }
            assertThat(等终态(TENANT, 排队Run).status()).isEqualTo(RunStatus.CANCELLED);

            // 未启动：门面 0 次调用、无任何 STEP_* 段（只有两条 RUN_META）
            assertThat(stub.callsForServer(RUNNER_B)).isEmpty();
            List<RunLogSegment> segments = 段(TENANT, 排队Run);
            assertThat(segments).extracting(RunLogSegment::kind).containsOnly(RunLogKind.RUN_META);
            assertThat(segments)
                    .extracting(RunLogSegment::payload)
                    .anySatisfy(payload -> assertThat(payload).contains("取消请求已记录"));
        }

        @Test
        @DisplayName("重试：缺确认 428 → 新 run 从头跑 + retryOf 链（1228–1230）")
        void 重试() {
            long repo = 建仓库(TENANT, "重试仓库");
            long pipeline = 建流水线(TENANT, repo, "重试线", 两步YAML);
            stub.enqueue(Optional.of(new CommandOutcome(0, "ok", "", false)));
            stub.enqueue(Optional.of(new CommandOutcome(1, "", "failed", false)));
            long 原Run = orchestration.submit(
                    TENANT, pipeline, TriggerKind.MANUAL, "alice", null, null, Instant.now());
            assertThat(等终态(TENANT, 原Run).status()).isEqualTo(RunStatus.FAILED);

            // 缺确认 → 428（04 §一 的 11 处之一）
            assertThatThrownBy(() -> orchestration.retry(TENANT, 原Run, null, "alice", Instant.now()))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                            .isEqualTo(ErrorCode.CONFIRMATION_REQUIRED));

            stub.enqueue(Optional.of(new CommandOutcome(0, "ok2", "", false)));
            stub.enqueue(Optional.of(new CommandOutcome(0, "ok2", "", false)));
            long 新Run = orchestration.retry(TENANT, 原Run, true, "alice", Instant.now());
            PipelineRun 新 = 等终态(TENANT, 新Run);

            assertThat(新.status()).isEqualTo(RunStatus.SUCCEEDED);
            assertThat(新.retryOfRunId()).isEqualTo(原Run);
            assertThat(新.triggerKind()).isEqualTo(TriggerKind.RETRY);
            // **从头跑**（不是从失败点）：新 run 的第 1 次调用 = 第 1 步的命令
            List<ScriptedExecutionStub.Call> calls = stub.calls();
            assertThat(calls).hasSize(4);
            assertThat(calls.get(2).command()).isEqualTo(calls.get(0).command());
            assertThat(calls.get(3).command()).isEqualTo(calls.get(1).command());
            assertThat(审计行(CiWriteSupport.ACTION_RUN_RETRIED, 新Run)).hasSize(1);
        }
    }

    // ────────────────────────── §4.2 快照 / 调度 / 清理 ──────────────────────────

    @Nested
    @DisplayName("快照、调度与清理（1231–1240）")
    class 快照调度清理 {

        @Test
        @DisplayName("修订快照：旧 run 不受新保存影响、新 run 用新修订（1231–1233）")
        void 修订快照() {
            long repo = 建仓库(TENANT, "快照仓库");
            String v1 = "stages:\n  - name: build\n    steps:\n      - name: s1\n        run: echo v1\n";
            long pipeline = 建流水线(TENANT, repo, "快照线", v1);
            stub.enqueue(Optional.of(new CommandOutcome(0, "v1", "", false)));
            long runA = orchestration.submit(
                    TENANT, pipeline, TriggerKind.MANUAL, "alice", null, null, Instant.now());
            assertThat(等终态(TENANT, runA).status()).isEqualTo(RunStatus.SUCCEEDED);

            // 保存新定义（revisionNo 1→2）——照 PipelineCommandService.update 的写路径
            CiPipeline loaded = pipelineRepository.findById(TENANT, pipeline).orElseThrow();
            String v2 = "stages:\n  - name: build\n    steps:\n      - name: s1\n        run: echo v2\n";
            loaded.update(v2, 手动(), RUNNER, "bob", Instant.now());
            assertThat(pipelineRepository.updateWithVersion(loaded).orElseThrow().revisionNo())
                    .isEqualTo(2);
            revisionRepository.insert(PipelineRevision.create(
                    TENANT, pipeline, 2, v2, "bob", Instant.now()));

            stub.enqueue(Optional.of(new CommandOutcome(0, "v2", "", false)));
            long runB = orchestration.submit(
                    TENANT, pipeline, TriggerKind.MANUAL, "bob", null, null, Instant.now());
            等终态(TENANT, runB);

            // ⚠️ D201：run 用**当时的**修订（不是「现在的定义」）
            List<ScriptedExecutionStub.Call> calls = stub.calls();
            assertThat(calls.get(0).command()).isEqualTo("echo v1");
            assertThat(calls.get(1).command()).isEqualTo("echo v2");
            assertThat(查运行(TENANT, runA).revisionNo()).isEqualTo(1);
            assertThat(查运行(TENANT, runB).revisionNo()).isEqualTo(2);
        }

        @Test
        @DisplayName("调度扫描：到期命中提交、错过的档期不补跑（1235–1237）")
        void 调度扫描() {
            long repo = 建仓库(TENANT, "调度仓库");
            long 每分钟线 = 建流水线(TENANT, repo, "每分钟线", 一步YAML,
                    new PipelineTriggers(true, null,
                            new PipelineTriggers.ScheduleTriggers(new CronExpression("* * * * *"))),
                    RUNNER);
            long 两点线 = 建流水线(TENANT, repo, "两点线", 一步YAML,
                    new PipelineTriggers(true, null,
                            new PipelineTriggers.ScheduleTriggers(new CronExpression("0 2 * * *"))),
                    RUNNER);
            // 扫描遍历全库——多入队几个（本用例之外的调度线也可能被扫到）
            for (int index = 0; index < 8; index++) {
                stub.enqueue(Optional.of(new CommandOutcome(0, "tick", "", false)));
            }

            ZoneId zone = ZoneId.systemDefault();
            Instant 错过的时刻 = LocalDateTime.of(LocalDate.now(zone), LocalTime.of(2, 5))
                    .atZone(zone).toInstant();
            triggerService.scanSchedules(错过的时刻);

            // 02:05 扫：02:00 的档期**不补跑**；每分钟线到期 → 提交
            assertThat(runRepository.findPage(TENANT, 两点线, null, null, 0, 10)).isEmpty();
            assertThat(runRepository.findPage(TENANT, 每分钟线, null, null, 0, 10)).hasSize(1);

            // 正点（02:00:30）扫 → 两点线到期提交（同一 cron 的正面）
            Instant 正点 = LocalDateTime.of(LocalDate.now(zone), LocalTime.of(2, 0, 30))
                    .atZone(zone).toInstant();
            triggerService.scanSchedules(正点);

            assertThat(runRepository.findPage(TENANT, 两点线, null, null, 0, 10))
                    .singleElement()
                    .satisfies(run -> {
                        assertThat(run.triggerKind()).isEqualTo(TriggerKind.SCHEDULE);
                        assertThat(run.triggeredBy()).isEqualTo("scheduler");
                    });

            // 收尾：等本用例的全部 run 到终态（执行线程异步——不让残留调用污染下一个用例）
            for (long pipeline : new long[] {每分钟线, 两点线}) {
                for (PipelineRun run : runRepository.findPage(TENANT, pipeline, null, null, 0, 10)) {
                    if (run.isActive()) {
                        等终态(TENANT, run.id());
                    }
                }
            }
        }

        @Test
        @DisplayName("保留期清理：逐租户独立（A=1 天、B=缺省 30 天）（1238–1240）")
        void 保留期清理() {
            when(systemConfigFacade.findInt(eq(TENANT), eq(CiConfigKeys.RUN_RETENTION_DAYS)))
                    .thenReturn(Optional.of(ResolvedConfig.ofTenant(1, TENANT)));

            long repoA = 建仓库(TENANT, "清理仓库A");
            long 线A = 建流水线(TENANT, repoA, "清理线A", 一步YAML);
            long repoB = 建仓库(OTHER_TENANT, "清理仓库B");
            long 线B = 建流水线(OTHER_TENANT, repoB, "清理线B", 一步YAML);

            long 超期A = 建终态运行(TENANT, 线A, repoA, 10);
            long 新近A = 建终态运行(TENANT, 线A, repoA, 0);
            long 超期B = 建终态运行(OTHER_TENANT, 线B, repoB, 10);
            建旧日志段(TENANT, 超期A, 10);
            建旧日志段(OTHER_TENANT, 超期B, 10);
            建旧修订(TENANT, 线A, 2, 10);
            建旧修订(OTHER_TENANT, 线B, 2, 10);

            housekeeping.purgeExpired();

            // A（1 天）：10 天前 → 删；刚建的 → 留
            assertThat(runRepository.findById(TENANT, 超期A)).isEmpty();
            assertThat(runLogRepository.findByRunId(TENANT, 超期A)).isEmpty();
            assertThat(runRepository.findById(TENANT, 新近A)).isPresent();
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM devops.ci_pipeline_revision"
                                    + " WHERE tenant_id = ? AND pipeline_id = ?",
                            Integer.class, TENANT, 线A))
                    .isEqualTo(1); // 只剩创建时那一版

            // B（缺省 30 天）：**同一个 10 天前** → 全部保留（一个租户的配置不影响另一个）
            assertThat(runRepository.findById(OTHER_TENANT, 超期B)).isPresent();
            assertThat(runLogRepository.findByRunId(OTHER_TENANT, 超期B)).hasSize(1);
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM devops.ci_pipeline_revision"
                                    + " WHERE tenant_id = ? AND pipeline_id = ?",
                            Integer.class, OTHER_TENANT, 线B))
                    .isEqualTo(2);
        }
    }

    // ────────────────────────── §4.3 并发闸门 + §4.4 webhook ──────────────────────────

    @Nested
    @DisplayName("并发闸门与 webhook 无会话路径（1241–1260 的服务层落点）")
    class 闸门与webhook {

        @Test
        @DisplayName("并发闸门端到端：第二次触发 409 带在跑 runId、终态后释放（1241–1242）")
        void 并发闸门() throws Exception {
            long repo = 建仓库(TENANT, "闸门二仓库");
            long pipeline = 建流水线(TENANT, repo, "闸门二线", 一步YAML);
            CountDownLatch entered = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            stub.blockWith(entered, release);
            stub.enqueue(Optional.of(new CommandOutcome(0, "ok", "", false)));
            stub.enqueue(Optional.of(new CommandOutcome(0, "ok2", "", false)));

            long 首Run = orchestration.submit(
                    TENANT, pipeline, TriggerKind.MANUAL, "alice", null, null, Instant.now());
            try {
                assertThat(entered.await(15, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> orchestration.submit(
                                TENANT, pipeline, TriggerKind.MANUAL, "bob", null, null, Instant.now()))
                        .isInstanceOf(NexoraException.class)
                        .satisfies(error -> {
                            assertThat(((NexoraException) error).getErrorCode())
                                    .isEqualTo(CiErrorCode.CI_RUN_ALREADY_RUNNING);
                            assertThat(error.getMessage()).contains("#" + 首Run);
                        });
            } finally {
                release.countDown();
            }
            assertThat(等终态(TENANT, 首Run).status()).isEqualTo(RunStatus.SUCCEEDED);

            // 终态释放闸门 → 可再触发
            long 次Run = orchestration.submit(
                    TENANT, pipeline, TriggerKind.MANUAL, "bob", null, null, Instant.now());
            assertThat(等终态(TENANT, 次Run).status()).isEqualTo(RunStatus.SUCCEEDED);
            assertThat(runRepository.findPage(TENANT, pipeline, null, null, 0, 10)).hasSize(2);
        }

        @Test
        @DisplayName("webhook 三段式：命中触发（origin=SCHEDULER）/ 分支不匹配静默 / token 错 401")
        void webhook三段式() {
            WebhookToken token = WebhookToken.generate();
            long repoId = 建仓库(TENANT, "钩子仓库", token);
            long pipeline = 建流水线(TENANT, repoId, "钩子线", 一步YAML,
                    new PipelineTriggers(true,
                            new PipelineTriggers.WebhookTriggers(List.of("push"), List.of("main")), null),
                    RUNNER);

            TriggerService.WebhookResult 命中 = triggerService.handleWebhook(
                    "gitea", token.plaintext(), "push", "{\"ref\":\"refs/heads/main\"}", Instant.now());
            assertThat(命中.triggered()).isTrue();
            assertThat(命中.runIds()).hasSize(1);
            PipelineRun run = 等终态(TENANT, 命中.runIds().get(0));
            assertThat(run.triggerKind()).isEqualTo(TriggerKind.WEBHOOK);
            assertThat(run.triggeredBy()).isEqualTo("webhook:" + repoId);
            // ⚠️ webhook 留痕分级 = SCHEDULER（不写审计——D111；与 M13 的定时采集同款）
            assertThat(stub.calls().get(0).origin()).isEqualTo(CommandOrigin.SCHEDULER);
            assertThat(runRepository.findPage(TENANT, pipeline, null, null, 0, 10)).hasSize(1);

            // 分支不匹配 → 静默（triggered=false，不含原因）
            TriggerService.WebhookResult 未命中 = triggerService.handleWebhook(
                    "gitea", token.plaintext(), "push", "{\"ref\":\"refs/heads/dev\"}", Instant.now());
            assertThat(未命中.triggered()).isFalse();
            assertThat(未命中.runIds()).isEmpty();

            // token 错 → 401（不带更多信息）
            assertThatThrownBy(() -> triggerService.handleWebhook(
                            "gitea", "whk_wrong", "push", "{\"ref\":\"refs/heads/main\"}", Instant.now()))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                            .isEqualTo(CiErrorCode.CI_WEBHOOK_TOKEN_INVALID));
        }

        @Test
        @DisplayName("webhook 命中停用仓库 → 静默不触发（外部不告知）")
        void webhook停用仓库静默() {
            WebhookToken token = WebhookToken.generate();
            long repoId = 建仓库(TENANT, "停用钩子仓库", token);
            建流水线(TENANT, repoId, "停用钩子线", 一步YAML,
                    new PipelineTriggers(true,
                            new PipelineTriggers.WebhookTriggers(List.of("push"), List.of("main")), null),
                    RUNNER);

            GitRepository loaded = repositoryRepository.findById(TENANT, repoId).orElseThrow();
            loaded.disable("alice", AT);
            repositoryRepository.updateWithVersion(loaded).orElseThrow();

            TriggerService.WebhookResult result = triggerService.handleWebhook(
                    "gitea", token.plaintext(), "push", "{\"ref\":\"refs/heads/main\"}", Instant.now());
            assertThat(result.triggered()).isFalse();
            assertThat(result.runIds()).isEmpty();
            assertThat(stub.calls()).isEmpty();
        }
    }

    // ────────────────────────── 夹具 ──────────────────────────

    /** 建仓（webhook token 每次新生成）。 */
    private long 建仓库(long tenant, String name) {
        return 建仓库(tenant, name, WebhookToken.generate());
    }

    /** 建仓（指定 token——webhook 用例要拿到明文）。 */
    private long 建仓库(long tenant, String name, WebhookToken token) {
        GitRepository repository = new GitRepository(
                tenant, new RepositoryName(name), GitProviderKind.GITEA,
                new RepoUrl("https://git.example.com/team/app.git"), new BranchName("main"),
                token, "GIT_TOKEN", "alice", AT);
        return repositoryRepository.insert(repository).id();
    }

    private static PipelineTriggers 手动() {
        return new PipelineTriggers(true, null, null);
    }

    /** 建流水线（手动触发 + 缺省 runner）+ 修订 1（执行链的**修订快照**依赖它）。 */
    private long 建流水线(long tenant, long repoId, String name, String yaml) {
        return 建流水线(tenant, repoId, name, yaml, 手动(), RUNNER);
    }

    private long 建流水线(
            long tenant, long repoId, String name, String yaml,
            PipelineTriggers triggers, long runnerServerId) {
        CiPipeline pipeline = pipelineRepository.insert(new CiPipeline(
                tenant, repoId, new PipelineName(name), yaml, triggers, runnerServerId, "alice", AT));
        revisionRepository.insert(PipelineRevision.create(
                tenant, pipeline.id(), 1, yaml, "alice", AT));
        return pipeline.id();
    }

    private void 变量(long tenant, Long pipelineId, String key, String value) {
        variableRepository.insert(new CiVariable(
                tenant, pipelineId, new VariableKey(key), new VariableValue(value), "alice", AT));
    }

    private void 秘密(long tenant, Long pipelineId, String key, String plaintext) {
        secretRepository.insert(new CiSecret(
                tenant, pipelineId, new SecretKey(key), secretCipher.encrypt(plaintext),
                secretCipher.currentKeyVersion(), "alice", AT));
    }

    /** 建一条已终态的 run（保留期用例的夹具——`created_at` 回拨）。 */
    private long 建终态运行(long tenant, long pipelineId, long repoId, long ageDays) {
        Instant createdAt = Instant.now().minus(ageDays, ChronoUnit.DAYS);
        PipelineRun run = runRepository.insert(new PipelineRun(
                tenant, pipelineId, "清理线", repoId, 1, RUNNER, TriggerKind.MANUAL,
                "tester", null, createdAt));
        runRepository.markRunningIfPending(tenant, run.id(), Instant.now());
        PipelineRun running = runRepository.findById(tenant, run.id()).orElseThrow();
        running.markSucceeded(Instant.now());
        runRepository.updateState(running);
        return run.id();
    }

    private void 建旧日志段(long tenant, long runId, long ageDays) {
        runLogRepository.insert(RunLogSegment.create(
                tenant, runId, 1, RunLogKind.RUN_META, null, "旧段", false,
                Instant.now().minus(ageDays, ChronoUnit.DAYS)));
    }

    private void 建旧修订(long tenant, long pipelineId, int revisionNo, long ageDays) {
        revisionRepository.insert(PipelineRevision.create(
                tenant, pipelineId, revisionNo,
                "stages:\n  - name: build\n    steps:\n      - name: s1\n        run: echo hi\n",
                "tester", Instant.now().minus(ageDays, ChronoUnit.DAYS)));
    }

    // ────────────────────────── 查询/等待 ──────────────────────────

    private PipelineRun 查运行(long tenant, long runId) {
        return runRepository.findById(tenant, runId).orElseThrow();
    }

    private List<RunLogSegment> 段(long tenant, long runId) {
        return runLogRepository.findByRunId(tenant, runId);
    }

    /** 某 run 的「步骤失败」文案（唯一的 STEP_FINISHED 段）。 */
    private String 步失败文案(long tenant, long runId) {
        return 段(tenant, runId).stream()
                .filter(segment -> segment.kind() == RunLogKind.STEP_FINISHED)
                .findFirst()
                .orElseThrow()
                .payload();
    }

    /** 查真审计库（{@code audit.audit_log}——顺带验证「执行线程的租户上下文」）。 */
    private List<Map<String, Object>> 审计行(String action, long runId) {
        return jdbc.queryForList(
                "SELECT tenant_id, resource_type, high_risk, result FROM audit.audit_log"
                        + " WHERE action = ? AND resource_id = ? ORDER BY id",
                action, String.valueOf(runId));
    }

    /**
     * 轮询等终态（超时上限 30s；失败时打印现场——09 §2.4 的纪律，不 sleep 猜固定时长）。
     *
     * @param tenant 租户
     * @param runId  运行
     * @return 终态 run
     */
    private PipelineRun 等终态(long tenant, long runId) {
        Instant deadline = Instant.now().plusSeconds(30);
        while (Instant.now().isBefore(deadline)) {
            PipelineRun run = runRepository.findById(tenant, runId).orElse(null);
            if (run != null && run.isTerminal()) {
                return run;
            }
            try {
                Thread.sleep(25);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("轮询被中断", interrupted);
            }
        }
        PipelineRun current = runRepository.findById(tenant, runId).orElse(null);
        throw new AssertionError(
                "等终态超时（30s）：run=" + current
                        + "；段=" + runLogRepository.findByRunId(tenant, runId)
                        + "；执行线程栈=" + 执行线程栈()
                        + "；PG 活动=" + jdbc.queryForList(
                                "SELECT pid, state, wait_event_type, wait_event,"
                                        + " cardinality(pg_blocking_pids(pid)) AS blockers,"
                                        + " left(query, 120) AS q"
                                        + " FROM pg_stat_activity"
                                        + " WHERE datname = current_database() AND pid <> pg_backend_pid()"));
    }

    /** 诊断用：ci-run-* 线程的状态与栈（只在超时时输出）。 */
    private static String 执行线程栈() {
        StringBuilder builder = new StringBuilder();
        Thread.getAllStackTraces().forEach((thread, stack) -> {
            if (thread.getName().startsWith("ci-run-")) {
                builder.append("\n--- ").append(thread.getName()).append(' ').append(thread.getState());
                for (StackTraceElement element : stack) {
                    builder.append("\n      ").append(element);
                }
            }
        });
        return builder.toString();
    }
}
