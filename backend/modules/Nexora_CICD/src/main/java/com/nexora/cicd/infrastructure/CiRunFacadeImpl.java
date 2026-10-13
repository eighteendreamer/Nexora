package com.nexora.cicd.infrastructure;

import com.nexora.cicd.api.CiRunFacade;
import com.nexora.cicd.api.RunResultSnapshot;
import com.nexora.cicd.application.RunOrchestrationService;
import com.nexora.cicd.application.RunQueryService;
import com.nexora.cicd.domain.model.PipelineRun;
import com.nexora.cicd.domain.model.TriggerKind;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 运行门面的实现（{@code api/CiRunFacade} 的唯一实现——薄委托，不开旁路）。
 *
 * <h2>⚠️ 复用 D101 整链</h2>
 * <p>{@link #submit} 直接委托 {@code RunOrchestrationService.submit}——
 * 闸门 / 策略 / 并发 / 审计全在链内（**没有**「跳过闸门」的开关）。
 * 触发来源映射为 {@code TriggerKind.MANUAL}（平台内调用方视作「用户动作」——
 * 留痕按 USER 级；M15 若要「不写审计」的来源语义，那时按纪律再加枚举值，登记）。
 *
 * <h2>⚠️ 失败翻译：链内异常 → 空返回（调用方按 Optional 分支）</h2>
 * <p>门面面向**程序化调用方**（不是终端用户）——「不存在 / 停用 / 闸门拒」都翻成
 * {@code Optional.empty()}（调用方拿不到异常类型也能安全处理）；
 * ⚠️ 其余异常（配置错误等）**不吞**（冒给调用方——那是真故障）。
 */
@Component("ciRunFacadeImpl")
public class CiRunFacadeImpl implements CiRunFacade {

    private final RunOrchestrationService orchestrationService;

    private final RunQueryService runQueryService;

    /**
     * 构造。
     *
     * @param orchestrationService 执行链唯一编排点
     * @param runQueryService      运行查询
     */
    public CiRunFacadeImpl(
            RunOrchestrationService orchestrationService, RunQueryService runQueryService) {
        this.orchestrationService = orchestrationService;
        this.runQueryService = runQueryService;
    }

    @Override
    public Optional<Long> submit(
            long tenantId, long pipelineId, String triggerSource, String operator) {
        try {
            return Optional.of(orchestrationService.submit(
                    tenantId, pipelineId, TriggerKind.MANUAL, triggerSource, null, null, Instant.now()));
        } catch (NexoraException rejected) {
            // 404（不存在）/ 409（停用 / 已有活跃 run）——对程序化调用方都是「这次没提交成」
            return Optional.empty();
        }
    }

    @Override
    public Optional<RunResultSnapshot> findResult(long tenantId, long runId) {
        try {
            PipelineRun run = runQueryService.requireExisting(tenantId, runId);
            return Optional.of(new RunResultSnapshot(
                    run.id(),
                    run.status().name(),
                    run.revisionNo(),
                    run.failedStepName(),
                    run.startedAt(),
                    run.finishedAt()));
        } catch (NexoraException notFound) {
            // 不存在 / 跨租户（**不区分**）——对程序化调用方都是「没有这个 run」
            return Optional.empty();
        }
    }
}
