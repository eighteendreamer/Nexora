package com.nexora.task.domain.model;

/**
 * 任务类型（5 值，{@code 02-domain-model.md} §2.2.2）。
 *
 * <p><strong>取值集合与库层 {@code ck_task_type} 必须逐字一致</strong>
 * （{@code 09-test-plan.md} §3.5 会断言）。
 *
 * <p><strong>为什么没有 {@code ISSUE} 这个类型</strong>（00-scope D1）：
 * 「Issue」是 {@code TASK} 之外所有类型的<strong>派生概念</strong>，不落列——
 * 落列就是第二个真相来源（「类型是 BUG」与「是不是 Issue」可能不一致）。
 * 派生判断由 {@link #isIssue()} 给出。
 *
 * <p><strong>只有 {@code BUG} 支持 {@code REOPENED} / {@code VERIFIED}</strong>
 * （{@code 02-domain-model.md} §2.2.2 D25）：{@code INCIDENT} <strong>不支持</strong>
 * ——虽然「故障」看起来也需要验证，但 §18 的原话是「Bug 额外两条」，只点名 Bug。
 * <strong>不为「看起来也应该」而放宽</strong>（放宽会让库层
 * {@code ck_task_verified_only_for_bug} 与枚举不一致）。
 */
public enum TaskType {

    /** 普通任务。 */
    TASK,

    /** 缺陷（<strong>唯一</strong>支持 {@code REOPENED} / {@code VERIFIED} 的类型）。 */
    BUG,

    /** 故障。 */
    INCIDENT,

    /** 改进。 */
    IMPROVEMENT,

    /** 技术债。 */
    TECHNICAL_DEBT;

    /**
     * 是不是 Issue（<strong>派生概念，不落列</strong>）。
     *
     * @return 非 {@code TASK} 返回 {@code true}
     */
    public boolean isIssue() {
        return this != TASK;
    }

    /**
     * 该类型是否允许 {@code REOPENED} / {@code VERIFIED} 两个状态。
     *
     * <p>与库层 {@code ck_task_verified_only_for_bug} 同一条规则：
     * {@code status NOT IN ('REOPENED','VERIFIED') OR task_type = 'BUG'}。
     *
     * @return 只有 {@code BUG} 返回 {@code true}
     */
    public boolean supportsVerification() {
        return this == BUG;
    }
}
