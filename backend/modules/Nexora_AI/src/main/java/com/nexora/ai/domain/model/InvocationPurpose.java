package com.nexora.ai.domain.model;

/**
 * 一次调用的用途（`01` D2206 —— 决定 `ai_invocation.purpose` 与审计动作）。
 *
 * <p>⚠️ 三个值对应 `06` §三 的三个审计动作（{@code ai.invoke.ops} / {@code .sql} / {@code .report}）——
 * 加第四个值时**必须**同时加一个审计动作，否则那类调用会「花了钱但没有合规记录」。
 */
public enum InvocationPurpose {

    /** AI Ops 分析。 */
    OPS_ANALYSIS,

    /** 自然语言 → SQL 提案。 */
    SQL_GENERATION,

    /** 自然语言 → 报表草稿。 */
    REPORT_DRAFT
}
