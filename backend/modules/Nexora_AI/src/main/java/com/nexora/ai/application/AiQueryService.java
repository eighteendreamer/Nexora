package com.nexora.ai.application;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.ai.domain.model.InvocationPurpose;
import com.nexora.ai.domain.model.InvocationStatus;
import com.nexora.ai.domain.repository.AiAnalysisStore;
import com.nexora.ai.domain.repository.AiInvocationStore;
import com.nexora.ai.domain.repository.AiProviderStore;
import com.nexora.ai.domain.repository.SqlProposalStore;
import com.nexora.ai.infrastructure.AiSettings;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.PageResult;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 本模块的读操作（{@code 04} 的 GET 端点）。
 *
 * <p>⚠️ 「历史为空」是 <b>200 + 空列表</b>，不是 404（{@code MEMORY.md} 4.5）。
 */
@Component("aiQueryService")
public class AiQueryService {

    /** 用量记录默认返回条数（概览页只看最近发生了什么）。 */
    public static final int DEFAULT_INVOCATION_LIMIT = 20;

    private final AiProviderStore providerStore;

    private final AiInvocationStore invocationStore;

    private final AiAnalysisStore analysisStore;

    private final SqlProposalStore proposalStore;

    private final AiSettings settings;

    /**
     * 构造。
     *
     * @param providerStore   provider 仓储
     * @param invocationStore 调用记录仓储
     * @param analysisStore   分析仓储
     * @param proposalStore   提案仓储
     * @param settings        配置
     */
    @SuppressWarnings("ParameterNumber")
    public AiQueryService(
            AiProviderStore providerStore,
            AiInvocationStore invocationStore,
            AiAnalysisStore analysisStore,
            SqlProposalStore proposalStore,
            AiSettings settings) {
        this.providerStore = providerStore;
        this.invocationStore = invocationStore;
        this.analysisStore = analysisStore;
        this.proposalStore = proposalStore;
        this.settings = settings;
    }

    /**
     * provider 列表（⚠️ 不含密钥）。
     *
     * @return 列表
     */
    @Transactional(readOnly = true)
    public List<AiViews.ProviderView> providers() {
        return providerStore.findAll().stream().map(AiViews.ProviderView::of).toList();
    }

    /**
     * 限额。
     *
     * @param tenantId 租户
     * @return 限额
     */
    public AiViews.LimitsView limits(long tenantId) {
        return new AiViews.LimitsView(
                settings.maxContextChars(tenantId),
                settings.maxOutputTokens(tenantId),
                settings.dailyCallLimit(tenantId),
                settings.pageMaxSize(tenantId));
    }

    /**
     * 用量概览（今日调用数 / 上限 / 今日失败数）。
     *
     * @param tenantId 租户
     * @param now      时间
     * @return 用量
     */
    @Transactional(readOnly = true)
    public AiViews.UsageView usage(long tenantId, Instant now) {
        Instant dayStart = AiInvoker.utcDayStart(now);
        return new AiViews.UsageView(
                invocationStore.countSince(tenantId, dayStart, null),
                settings.dailyCallLimit(tenantId),
                invocationStore.countSince(tenantId, dayStart, InvocationStatus.FAILED));
    }

    /**
     * 调用记录分页。
     *
     * @param tenantId 租户
     * @param purpose  用途（可空）
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页
     */
    @Transactional(readOnly = true)
    public PageResult<AiViews.InvocationView> invocations(
            long tenantId, InvocationPurpose purpose, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = clamp(pageSize, tenantId);
        return PageResult.of(
                invocationStore.findPage(tenantId, purpose, (safePage - 1) * safeSize, safeSize)
                        .stream().map(AiViews.InvocationView::of).toList(),
                safePage, safeSize, invocationStore.count(tenantId, purpose));
    }

    /**
     * 分析分页。
     *
     * @param tenantId 租户
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页
     */
    @Transactional(readOnly = true)
    public PageResult<AiViews.AnalysisView> analyses(long tenantId, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = clamp(pageSize, tenantId);
        return PageResult.of(
                analysisStore.findPage(tenantId, (safePage - 1) * safeSize, safeSize)
                        .stream().map(AiViews.AnalysisView::of).toList(),
                safePage, safeSize, analysisStore.count(tenantId));
    }

    /**
     * 分析详情。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 视图
     * @throws NexoraException 不存在（404）
     */
    @Transactional(readOnly = true)
    public AiViews.AnalysisView analysis(long tenantId, long id) {
        return AiViews.AnalysisView.of(analysisStore.findById(tenantId, id).orElseThrow(
                () -> new NexoraException(AiErrorCode.AI_ANALYSIS_NOT_FOUND, "分析结果不存在")));
    }

    /**
     * 提案分页。
     *
     * @param tenantId 租户
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页
     */
    @Transactional(readOnly = true)
    public PageResult<AiViews.SqlProposalView> proposals(long tenantId, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = clamp(pageSize, tenantId);
        return PageResult.of(
                proposalStore.findPage(tenantId, (safePage - 1) * safeSize, safeSize)
                        .stream().map(AiViews.SqlProposalView::of).toList(),
                safePage, safeSize, proposalStore.count(tenantId));
    }

    /**
     * 提案详情。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 视图
     * @throws NexoraException 不存在（404）
     */
    @Transactional(readOnly = true)
    public AiViews.SqlProposalView proposal(long tenantId, long id) {
        return AiViews.SqlProposalView.of(proposalStore.findById(tenantId, id).orElseThrow(
                () -> new NexoraException(
                        AiErrorCode.AI_SQL_PROPOSAL_NOT_FOUND, "SQL 提案不存在")));
    }

    private int clamp(int pageSize, long tenantId) {
        return Math.min(Math.max(1, pageSize), settings.pageMaxSize(tenantId));
    }
}
