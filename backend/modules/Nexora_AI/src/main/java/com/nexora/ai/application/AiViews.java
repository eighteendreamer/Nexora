package com.nexora.ai.application;

import com.nexora.ai.domain.model.AiAnalysis;
import com.nexora.ai.domain.model.AiInvocation;
import com.nexora.ai.domain.model.AiProvider;
import com.nexora.ai.domain.model.AnalysisFinding;
import com.nexora.ai.domain.model.ReportDraft;
import com.nexora.ai.domain.model.SqlProposal;
import java.time.Instant;
import java.util.List;

/**
 * 本模块的对外视图（{@code 04} 的响应形状）。
 *
 * <h2>⚠️⚠️ {@link ProviderView} <b>没有</b> {@code apiKey} 字段</h2>
 * <p>不是「有但不填」，而是**形状上不存在**（`01` D2205）。
 * 连掩码都不给：掩码会泄露长度与前缀，且会让下一个人做「回显式编辑」
 * （把掩码当值提交 → 把真密钥覆盖成 {@code sk-****}）。
 * → 由 `09` 的守卫断言这个 record 的分量集合（加字段会红）。
 */
public final class AiViews {

    private AiViews() {
    }

    /**
     * Provider 视图（⚠️ 无密钥）。
     *
     * @param id                 标识
     * @param code               编码
     * @param kind               协议种类
     * @param baseUrl            基地址（⚠️ 要完整显示 —— 它决定数据发给谁）
     * @param model              模型名
     * @param timeoutSeconds     超时
     * @param maxOutputTokens    输出上限
     * @param supportsJsonSchema 是否支持 json_schema
     * @param enabled            启用态
     * @param hasApiKey          是否配了密钥（⚠️ 只给布尔，不给掩码）
     * @param version            版本
     */
    @SuppressWarnings("ParameterNumber")
    public record ProviderView(
            long id,
            String code,
            String kind,
            String baseUrl,
            String model,
            int timeoutSeconds,
            int maxOutputTokens,
            boolean supportsJsonSchema,
            boolean enabled,
            boolean hasApiKey,
            long version) {

        /**
         * 装配。
         *
         * @param provider 聚合
         * @return 视图
         */
        public static ProviderView of(AiProvider provider) {
            return new ProviderView(
                    provider.id(), provider.code().value(), provider.kind().name(),
                    provider.baseUrl().value(), provider.model().value(),
                    provider.timeoutSeconds(), provider.maxOutputTokens(),
                    provider.supportsJsonSchema(), provider.enabled(), provider.hasApiKey(),
                    provider.version());
        }
    }

    /**
     * 调用记录视图。
     *
     * @param id                 标识
     * @param purpose            用途
     * @param status             状态
     * @param providerCode       provider 快照
     * @param model              模型快照
     * @param promptTokens       输入 token
     * @param completionTokens   输出 token
     * @param tokensEstimated    是否估算
     * @param latencyMs          延迟
     * @param errorCode          错误码（成功时 null）
     * @param createdAt          时间
     */
    @SuppressWarnings("ParameterNumber")
    public record InvocationView(
            long id,
            String purpose,
            String status,
            String providerCode,
            String model,
            int promptTokens,
            int completionTokens,
            boolean tokensEstimated,
            int latencyMs,
            String errorCode,
            Instant createdAt) {

        /**
         * 装配。
         *
         * @param invocation 记录
         * @return 视图
         */
        public static InvocationView of(AiInvocation invocation) {
            return new InvocationView(
                    invocation.id(), invocation.purpose().name(), invocation.status().name(),
                    invocation.providerCode(), invocation.model(),
                    invocation.usage().promptTokens(), invocation.usage().completionTokens(),
                    invocation.usage().estimated(), invocation.latencyMs(),
                    invocation.errorCode(), invocation.createdAt());
        }
    }

    /**
     * 一条结论。
     *
     * @param kind    种类
     * @param summary 内容
     */
    public record FindingView(String kind, String summary) {

        /**
         * 装配。
         *
         * @param finding 结论
         * @return 视图
         */
        public static FindingView of(AnalysisFinding finding) {
            return new FindingView(finding.kind().name(), finding.summary());
        }
    }

    /**
     * 分析视图。
     *
     * @param id           标识
     * @param subject      主题
     * @param summary      摘要
     * @param findings     结论
     * @param invocationId 调用
     * @param createdAt    时间
     */
    public record AnalysisView(
            long id,
            String subject,
            String summary,
            List<FindingView> findings,
            long invocationId,
            Instant createdAt) {

        /**
         * 装配。
         *
         * @param analysis 聚合
         * @return 视图
         */
        public static AnalysisView of(AiAnalysis analysis) {
            return new AnalysisView(
                    analysis.id(), analysis.subject(), analysis.summary(),
                    analysis.findings().stream().map(FindingView::of).toList(),
                    analysis.invocationId(), analysis.createdAt());
        }
    }

    /**
     * SQL 提案视图。
     *
     * @param id                标识
     * @param connectionId      连接
     * @param naturalLanguage   自然语言
     * @param generatedSql      SQL
     * @param validationPassed  校验是否通过
     * @param validationMessage 校验原因
     * @param status            状态
     * @param executedRows      行数（未执行为 null）
     * @param invocationId      调用
     * @param version           版本
     * @param createdAt         时间
     */
    @SuppressWarnings("ParameterNumber")
    public record SqlProposalView(
            long id,
            long connectionId,
            String naturalLanguage,
            String generatedSql,
            boolean validationPassed,
            String validationMessage,
            String status,
            Integer executedRows,
            long invocationId,
            long version,
            Instant createdAt) {

        /**
         * 装配。
         *
         * @param proposal 聚合
         * @return 视图
         */
        public static SqlProposalView of(SqlProposal proposal) {
            return new SqlProposalView(
                    proposal.id(), proposal.connectionId(), proposal.naturalLanguage(),
                    proposal.generatedSql(), proposal.validationPassed(),
                    proposal.validationMessage(), proposal.status().name(),
                    proposal.executedRows(), proposal.invocationId(), proposal.version(),
                    proposal.createdAt());
        }
    }

    /**
     * 报表草稿视图（⚠️ 草稿不落库，只有这一次返回）。
     *
     * @param draft        草稿
     * @param invocationId 产生它的调用
     */
    public record ReportDraftView(ReportDraft draft, long invocationId) {
    }

    /**
     * 限额。
     *
     * @param maxContextChars 上下文上限（字符）
     * @param maxOutputTokens 输出 token 上限
     * @param dailyCallLimit  日调用上限
     * @param pageMaxSize     分页上限
     */
    public record LimitsView(
            int maxContextChars, int maxOutputTokens, int dailyCallLimit, int pageMaxSize) {
    }

    /**
     * 用量概览（`07` §二 的头部）。
     *
     * @param todayCalls    今日调用数（含失败）
     * @param dailyCallLimit 日上限
     * @param todayFailed   今日失败数
     */
    public record UsageView(long todayCalls, int dailyCallLimit, long todayFailed) {
    }
}
