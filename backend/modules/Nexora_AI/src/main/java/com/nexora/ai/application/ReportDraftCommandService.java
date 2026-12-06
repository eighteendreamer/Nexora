package com.nexora.ai.application;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.ai.domain.model.AiProvider;
import com.nexora.ai.domain.model.InvocationPurpose;
import com.nexora.ai.domain.model.PromptDigest;
import com.nexora.ai.domain.model.ReportDraft;
import com.nexora.ai.domain.port.ChatMessage;
import com.nexora.ai.domain.service.PromptBudget;
import com.nexora.ai.infrastructure.AiSettings;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.api.DatabaseQueryFacade;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * AI Report（{@code 04} §2.4 的端点 13）。
 *
 * <h2>⚠️ 只产出草稿，<b>不</b>落库（`01` D2211）</h2>
 * <p>M18 的 Dataset 必须**校验过**才能被图表渲染；AI 生成的东西必然未校验，
 * 直接落库 = 批量产出「点了就 400」的脏数据。
 * → 草稿只回给前端预填表单，保存与校验走 M18 自己的端点。
 *
 * <p>⚠️ 因此本服务**没有**仓储依赖 —— 它唯一写的东西是 {@code ai_invocation}（由 {@link AiInvoker} 负责）。
 */
@Component("aiReportDraftCommandService")
public class ReportDraftCommandService {

    private final AiInvoker invoker;

    private final AiContracts contracts;

    private final AiSettings settings;

    private final AiWriteSupport writeSupport;

    private final ObjectProvider<DatabaseQueryFacade> queryFacadeProvider;

    /**
     * 构造。
     *
     * @param invoker             调用编排
     * @param contracts           契约
     * @param settings            配置
     * @param writeSupport        审计载体
     * @param queryFacadeProvider 可选数据库查询门面（按 connectionId 自动读取表结构）
     */
    public ReportDraftCommandService(
            AiInvoker invoker,
            AiContracts contracts,
            AiSettings settings,
            AiWriteSupport writeSupport,
            ObjectProvider<DatabaseQueryFacade> queryFacadeProvider) {
        this.invoker = invoker;
        this.contracts = contracts;
        this.settings = settings;
        this.writeSupport = writeSupport;
        this.queryFacadeProvider = queryFacadeProvider;
    }

    /**
     * 生成报表草稿。
     *
     * @param tenantId 租户
     * @param request  请求
     * @param now      时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 缺参数（400）/ 上下文超限（400）/ 上游（502/504）
     */
    @Transactional
    public AiViews.ReportDraftView draft(
            long tenantId, AiRequests.DraftReport request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "AI 起草报表");
        if (request.naturalLanguage() == null || request.naturalLanguage().isBlank()) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须描述你要什么报表");
        }
        String schemaText = request.schemaText() == null ? "" : request.schemaText().trim();
        if (schemaText.isEmpty() && request.connectionId() != null && request.connectionId() > 0) {
            DatabaseQueryFacade facade = queryFacadeProvider.getIfAvailable();
            if (facade != null) {
                int budget = Math.max(512, Math.min(8000, settings.maxContextChars(tenantId) / 2));
                schemaText = facade
                        .describeSchema(tenantId, request.connectionId(), 30, budget)
                        .orElse("");
            }
        }
        // ⚠️ 自然语言 + 表结构**一起**计入上下文预算（分开算会漏）
        PromptBudget.joinWithin(
                settings.maxContextChars(tenantId), request.naturalLanguage(), schemaText);

        AiProvider provider = invoker.resolveProvider();
        List<ChatMessage> messages =
                contracts.reportMessages(request.naturalLanguage(), schemaText);
        var chatRequest = contracts.requestFor(
                provider, messages, contracts.reportSchema(),
                Math.min(provider.maxOutputTokens(), settings.maxOutputTokens(tenantId)));

        AiInvoker.Outcome<ReportDraft> outcome = invoker.invoke(
                tenantId,
                provider,
                InvocationPurpose.REPORT_DRAFT,
                PromptDigest.of(request.naturalLanguage() + "\n" + schemaText),
                chatRequest,
                contracts::parseReport,
                now);
        ReportDraft draft = outcome.value();
        // ⚠️ 草稿里的 SQL 也要过只读校验：它会成为 M18 数据集的一部分
        var guard = com.nexora.ai.domain.service.ReadOnlySqlGuard.check(draft.sql());
        if (!guard.passed()) {
            throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID,
                    "模型给出的报表 SQL 不是只读的：" + guard.message());
        }
        writeSupport.audit(
                outcome.invocation().id(),
                AiWriteSupport.ACTION_INVOKE_REPORT,
                true,
                "AI 起草报表「" + draft.datasetName() + "」chartType=" + draft.chartType()
                        + " tokens=" + outcome.invocation().usage().total());
        return new AiViews.ReportDraftView(draft, outcome.invocation().id());
    }
}
