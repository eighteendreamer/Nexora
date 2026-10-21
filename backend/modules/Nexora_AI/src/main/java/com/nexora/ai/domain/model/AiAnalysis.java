package com.nexora.ai.domain.model;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.List;

/**
 * 一次运维分析的结论（{@code 02} §4.3）。
 *
 * <h2>⚠️⚠️ 这个表里<b>每一行都是成功的结论</b></h2>
 * <p>失败的调用只留 {@link AiInvocation}（`FAILED`），**不产生** {@code AiAnalysis}
 * （{@code 02} §3.2）。→ 好处：前端列历史时不必过滤「哪些是空壳」，
 * 也不必回答「一条失败的分析该显示什么」。
 *
 * <h2>⚠️ {@code findings} 不能为空</h2>
 * <p>空列表有两种来源：模型确实没给出东西（那这次调用该算失败）、
 * 或者解析丢了（那是 bug）。两种都不该以「一条成功的分析」的形式落库 ——
 * 否则页面上会出现「有结论标题、下面一片空白」的卡片。
 * → 领域层拒 + 库层 {@code ck_ai_analysis_findings} 拒（`03` §二 闸门 ④）。
 */
public final class AiAnalysis {

    /** 结论条数上限（防模型刷屏）。 */
    public static final int MAX_FINDINGS = 20;

    private final Long id;
    private final long tenantId;
    private final String subject;
    private final String summary;
    private final List<AnalysisFinding> findings;
    private final long invocationId;
    private final Instant createdAt;

    private AiAnalysis(
            Long id,
            long tenantId,
            String subject,
            String summary,
            List<AnalysisFinding> findings,
            long invocationId,
            Instant createdAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.subject = subject;
        this.summary = summary;
        this.findings = List.copyOf(findings);
        this.invocationId = invocationId;
        this.createdAt = createdAt;
    }

    /**
     * 新建（未落库）。
     *
     * @param tenantId     租户
     * @param subject      主题
     * @param summary      结论摘要
     * @param findings     结论列表（**非空**、≤ 20）
     * @param invocationId 产生它的调用
     * @param now          时间
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static AiAnalysis create(
            long tenantId,
            String subject,
            String summary,
            List<AnalysisFinding> findings,
            long invocationId,
            Instant now) {
        if (subject == null || subject.isBlank()) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "分析主题不能为空");
        }
        String trimmedSubject = subject.trim();
        if (trimmedSubject.length() > 200) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "分析主题最长 200 字符");
        }
        if (summary == null || summary.isBlank()) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "分析结论不能为空");
        }
        if (findings == null || findings.isEmpty()) {
            throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID, "分析结论列表不能为空（模型没有给出任何发现）");
        }
        if (findings.size() > MAX_FINDINGS) {
            throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID, "分析结论最多 " + MAX_FINDINGS + " 条");
        }
        return new AiAnalysis(
                null, tenantId, trimmedSubject, summary.trim(), findings, invocationId, now);
    }

    /**
     * 从持久化恢复。
     *
     * @param id           标识
     * @param tenantId     租户
     * @param subject      主题
     * @param summary      摘要
     * @param findings     结论
     * @param invocationId 调用
     * @param createdAt    创建
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static AiAnalysis restore(
            Long id,
            long tenantId,
            String subject,
            String summary,
            List<AnalysisFinding> findings,
            long invocationId,
            Instant createdAt) {
        return new AiAnalysis(id, tenantId, subject, summary, findings, invocationId, createdAt);
    }

    /** @return 标识 */
    public Long id() {
        return id;
    }

    /** @return 租户 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 主题 */
    public String subject() {
        return subject;
    }

    /** @return 摘要 */
    public String summary() {
        return summary;
    }

    /** @return 结论列表 */
    public List<AnalysisFinding> findings() {
        return findings;
    }

    /** @return 产生它的调用 */
    public long invocationId() {
        return invocationId;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }
}
