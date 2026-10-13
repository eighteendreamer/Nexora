package com.nexora.cicd.domain.model;

/**
 * 日志段的种类（{@code 02-domain-model.md} §六 —— {@code ci_run_log.kind} 的四值）。
 *
 * <p>每步三条 + 运行级 meta（{@code 01} D105）：
 * <pre>
 * RUN_META       运行级事件（开始 / 取消请求 / 结束——无 stepName）
 * STEP_STARTED   步骤开始（meta）
 * STEP_OUTPUT    输出（stdout+stderr 合并、截断至段上限；**已脱敏**）
 * STEP_FINISHED  步骤结束（meta——exitCode / 耗时；**三类失败的人话**在 payload）
 * </pre>
 *
 * <p>库层同源：{@code ck_ci_run_log_kind}。⚠️ 顺序即时间序（{@code seq} 递增），
 * 前端按 {@code afterSeq} 增量拉取（{@code 04} §3.3）。
 */
public enum RunLogKind {

    /** 运行级 meta（无步骤名——双向形状的一半）。 */
    RUN_META,

    /** 步骤开始。 */
    STEP_STARTED,

    /** 步骤输出（已脱敏——D105 在写侧）。 */
    STEP_OUTPUT,

    /** 步骤结束（成功 / 三类失败）。 */
    STEP_FINISHED;

    /**
     * 是否必须携带步骤名（RUN_META 则必须为 null——双向形状）。
     *
     * @return {@code true} = 三个 STEP_* 种类
     */
    public boolean requiresStepName() {
        return this != RUN_META;
    }
}
