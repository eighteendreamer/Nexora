package com.nexora.cicd.domain.model;

/**
 * 步骤状态（{@code 01} §一 的包布局——**执行线程内的进度**，不落 run 表）。
 *
 * <p>⚠️ 它**不是**库列：run 只存粗粒度进度（D203）；步骤级的可观察事实在
 * {@code ci_run_log} 的分段 meta 里（{@code STEP_STARTED} / {@code STEP_FINISHED}）——
 * 本枚举是编排循环内的记账（服务与测试用），持久化不经过它。
 *
 * <pre>
 * PENDING → RUNNING → { SUCCEEDED | FAILED }
 * 失败之后的下游步骤 = SKIPPED（**不是「允许失败」**——02 §4.2 划界）
 * </pre>
 */
public enum StepStatus {

    /** 未开始。 */
    PENDING,

    /** 执行中。 */
    RUNNING,

    /** 0 退出码。 */
    SUCCEEDED,

    /** 非零退出码 / 命中危险命令被拒 / 通道异常（三种失败在 meta 文案里区分——`04` §3.3）。 */
    FAILED,

    /** 上游失败后的下游形态（fail-fast——**没有段、没有输出**）。 */
    SKIPPED
}
