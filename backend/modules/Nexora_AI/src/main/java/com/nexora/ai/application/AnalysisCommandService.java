package com.nexora.ai.application;

import com.nexora.ai.domain.model.AiAnalysis;
import com.nexora.ai.domain.model.AiProvider;
import com.nexora.ai.domain.model.InvocationPurpose;
import com.nexora.ai.domain.model.PromptDigest;
import com.nexora.ai.domain.port.ChatMessage;
import com.nexora.ai.domain.repository.AiAnalysisStore;
import com.nexora.ai.domain.service.PromptBudget;
import com.nexora.ai.infrastructure.AiSettings;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI Ops 分析（{@code 04} §2.2 的端点 5）。
 *
 * <h2>⚠️⚠️ 上下文超限 → <b>400</b>，不静默截断</h2>
 * <p>{@code 01} D2208：静默截断会让模型基于残缺数据给出「像是对的」结论 ——
 * 那比报错危险得多（用户会相信那个结论）。
 */
@Component("aiAnalysisCommandService")
public class AnalysisCommandService {

    private final AiInvoker invoker;

    private final AiContracts contracts;

    private final AiAnalysisStore analysisStore;

    private final AiSettings settings;

    private final AiWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param invoker       调用编排
     * @param contracts     契约（prompt / schema / 解析）
     * @param analysisStore 分析仓储
     * @param settings      配置（上下文上限 / 输出上限）
     * @param writeSupport  审计载体
     */
    @SuppressWarnings("ParameterNumber")
    public AnalysisCommandService(
            AiInvoker invoker,
            AiContracts contracts,
            AiAnalysisStore analysisStore,
            AiSettings settings,
            AiWriteSupport writeSupport) {
        this.invoker = invoker;
        this.contracts = contracts;
        this.analysisStore = analysisStore;
        this.settings = settings;
        this.writeSupport = writeSupport;
    }

    /**
     * 分析。
     *
     * @param tenantId 租户
     * @param request  请求
     * @param now      时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 缺参数（400）/ 上下文超限（400）/ 超限（429）/ 上游（502/504）
     */
    @Transactional
    public AiViews.AnalysisView analyze(
            long tenantId, AiRequests.AnalyzeOps request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "AI 分析");
        if (request.subject() == null || request.subject().isBlank()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须指定分析主题（subject）");
        }
        if (request.context() == null || request.context().isBlank()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须提供上下文（context）");
        }
        // ⚠️ 先判预算再发请求：省钱，且报错信息更直接
        PromptBudget.requireWithin(request.context(), settings.maxContextChars(tenantId));

        AiProvider provider = invoker.resolveProvider();
        List<ChatMessage> messages = contracts.opsMessages(request.subject(), request.context());
        var chatRequest = contracts.requestFor(
                provider, messages, contracts.opsSchema(),
                Math.min(provider.maxOutputTokens(), settings.maxOutputTokens(tenantId)));

        AiInvoker.Outcome<AiContracts.OpsPayload> outcome = invoker.invoke(
                tenantId,
                provider,
                InvocationPurpose.OPS_ANALYSIS,
                PromptDigest.of(request.subject() + "\n" + request.context()),
                chatRequest,
                contracts::parseOps,
                now);
        // ⚠️ 解析发生在「调用记录还没写」的时候 → 聚合在拿到 invocationId 之后再创建
        AiAnalysis persisted = analysisStore.insert(AiAnalysis.create(
                tenantId, request.subject(), outcome.value().summary(),
                outcome.value().findings(), outcome.invocation().id(), now));
        writeSupport.audit(
                persisted.id(),
                AiWriteSupport.ACTION_INVOKE_OPS,
                true,
                "AI 分析「" + persisted.subject() + "」provider="
                        + outcome.provider().code().value()
                        + " contextChars=" + PromptBudget.count(request.context())
                        + " tokens=" + outcome.invocation().usage().total()
                        + " findings=" + persisted.findings().size());
        return AiViews.AnalysisView.of(persisted);
    }
}
