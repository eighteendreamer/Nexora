package com.nexora.ai.application;

/**
 * 本模块的请求体（{@code 04} §三 的落点）。
 *
 * <p>⚠️ {@code confirmed} 一律 {@link Boolean}：缺字段 = {@code null} = 未确认 → 428，
 * 而不是拆箱 NPE → 500。
 */
public final class AiRequests {

    private AiRequests() {
    }

    /**
     * 建 provider。
     *
     * @param code               编码
     * @param baseUrl            基地址
     * @param model              模型名
     * @param apiKey             明文密钥（可空 —— 本地模型不需要）
     * @param timeoutSeconds     超时（可空 → 30）
     * @param maxOutputTokens    输出上限（可空 → 2048）
     * @param supportsJsonSchema 是否支持 json_schema
     * @param confirmed          二次确认
     */
    @SuppressWarnings("ParameterNumber")
    public record SaveProvider(
            String code,
            String baseUrl,
            String model,
            String apiKey,
            Integer timeoutSeconds,
            Integer maxOutputTokens,
            Boolean supportsJsonSchema,
            Boolean confirmed) {
    }

    /**
     * 改 provider。
     *
     * <h2>⚠️ {@code apiKey} 的三态</h2>
     * <ul>
     *   <li>字段**缺省**（{@code null}）→ 不改密钥；</li>
     *   <li>非空字符串 → 换成这个新密钥；</li>
     *   <li>空字符串 {@code ""} → **清空**（本地 Ollama 一类不需要密钥）。</li>
     * </ul>
     * ⚠️ 刻意**不用** {@code null} 表示清空 —— PATCH 里 {@code null} 的通行语义是「不改」
     * （{@code MEMORY.md} 2.14）。
     *
     * @param baseUrl            基地址（可空 = 不改）
     * @param model              模型（可空 = 不改）
     * @param apiKey             密钥（见上）
     * @param timeoutSeconds     超时（可空 = 不改）
     * @param maxOutputTokens    输出上限（可空 = 不改）
     * @param supportsJsonSchema 是否支持 json_schema（可空 = 不改）
     * @param enabled            启用态（可空 = 不改）
     * @param version            期望版本
     * @param confirmed          二次确认
     */
    @SuppressWarnings("ParameterNumber")
    public record UpdateProvider(
            String baseUrl,
            String model,
            String apiKey,
            Integer timeoutSeconds,
            Integer maxOutputTokens,
            Boolean supportsJsonSchema,
            Boolean enabled,
            Long version,
            Boolean confirmed) {
    }

    /**
     * 运维分析。
     *
     * @param subject   主题
     * @param context   上下文（⚠️ 有界，超限 400）
     * @param confirmed 二次确认
     */
    public record AnalyzeOps(String subject, String context, Boolean confirmed) {
    }

    /**
     * 生成 SQL 提案。
     *
     * @param connectionId    M17 的连接标识
     * @param naturalLanguage 自然语言
     * @param confirmed       二次确认
     */
    public record ProposeSql(Long connectionId, String naturalLanguage, Boolean confirmed) {
    }

    /**
     * 生成报表草稿。
     *
     * @param connectionId    M17 的连接标识（前端预填 M18 时用）
     * @param naturalLanguage 自然语言
     * @param schemaText      表结构文本（⚠️ 由调用方给 —— M17 的 api 没有 schema 门面）
     * @param confirmed       二次确认
     */
    public record DraftReport(
            Long connectionId, String naturalLanguage, String schemaText, Boolean confirmed) {
    }

    /**
     * 处置提案（执行 / 拒绝）。
     *
     * @param version   期望版本（乐观锁）
     * @param confirmed 二次确认
     */
    public record UpdateProposal(Long version, Boolean confirmed) {
    }
}
