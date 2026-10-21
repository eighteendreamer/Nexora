package com.nexora.cicd.application;

import com.nexora.cicd.adapter.output.alert.CiNotificationAdapter;
import com.nexora.cicd.domain.model.PipelineRun;
import com.nexora.cicd.domain.repository.GitRepositoryRepository;
import com.nexora.cicd.domain.repository.PipelineRunRepository;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 运行失败收尾（终态 + 通知）与看门狗兜底。
 *
 * <h2>⚠️ 为什么从 {@link RunOrchestrationService} 抽出来</h2>
 * <p>那个类已经抽走了 {@link RunContextLoader}（定义/变量/秘密装载）与
 * {@link RunLogWriter}（段编号 + 落库），并写明「本类只保留<b>编排</b>」。
 * 补完这一块后它从 516 行回到 500 行以内 —— <b>500 行的文件长限制就是「该抽了」的信号</b>，
 * 不是靠压缩格式绕过去的。
 *
 * <p>⚠️ 抽出后 {@code RunOrchestrationService} <b>不再依赖</b>
 * {@code GitRepositoryRepository} 与 {@code CiNotificationAdapter}（它们只被失败收尾用到）——
 * 这也是判据：一个依赖只服务一段职责，说明那段职责该独立。
 *
 * <h2>⚠️ 顺序纪律（{@code 06-event-contract.md}）</h2>
 * <p><b>先落终态、后通知</b>：通知失败不能影响「这次运行已经失败」这个事实。
 */
@Component
public class RunFailureHandler {

    private static final Logger log = LoggerFactory.getLogger(RunFailureHandler.class);

    /** 内部错误哨兵步名（看门狗用——≤128 字符）。 */
    private static final String INTERNAL_ERROR_STEP = "(internal-error)";

    private final PipelineRunRepository runRepository;

    private final GitRepositoryRepository repositoryRepository;

    private final CiNotificationAdapter notificationAdapter;

    /**
     * 构造。
     *
     * @param runRepository        运行仓储
     * @param repositoryRepository 仓库仓储（失败通知里的仓库名）
     * @param notificationAdapter  通知适配器（仅 FAILED）
     */
    public RunFailureHandler(
            PipelineRunRepository runRepository,
            GitRepositoryRepository repositoryRepository,
            CiNotificationAdapter notificationAdapter) {
        this.runRepository = runRepository;
        this.repositoryRepository = repositoryRepository;
        this.notificationAdapter = notificationAdapter;
    }

    /**
     * 失败终态 + 通知（**先落终态、后通知**——{@code 06} 的顺序纪律）。
     *
     * @param staleRun 调用方手上的（可能过期的）运行
     * @param stepName 失败步骤名
     * @param metaText 失败原因（不含命令原文与日志内容）
     */
    public void failRun(PipelineRun staleRun, String stepName, String metaText) {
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

    /**
     * 看门狗兜底（异常逃逸时的最后防线）。
     *
     * <p>⚠️ 这里<b>吞掉</b>收尾自身的异常：它已经是最后一道防线，
     * 再抛出去只会让执行线程带着异常结束，而 run 依旧停在活跃态。
     *
     * @param tenantId    租户
     * @param runId       运行标识
     * @param currentStep 当前步骤（可空 → 用哨兵步名）
     */
    public void watchdogFail(long tenantId, long runId, String currentStep) {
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
}
