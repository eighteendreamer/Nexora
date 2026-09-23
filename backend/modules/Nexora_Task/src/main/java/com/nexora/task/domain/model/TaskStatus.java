package com.nexora.task.domain.model;

import java.util.Set;

/**
 * 任务状态（7 态，{@code 02-domain-model.md} §2.2.3）。
 *
 * <p><strong>状态机不在本枚举里实现</strong>：枚举只提供<strong>分类判断</strong>，
 * 完整的流转表在 {@link com.nexora.task.domain.service.TaskStatusPolicy}
 * （与 M07 的 {@code RequirementStatus} 同一取舍）。
 * 理由：状态是<strong>图</strong>（有分支），把流转表放进枚举会让枚举变成
 * 一个「规则表容器」，既不便测试也不便阅读。
 *
 * <pre>
 *                  start              submit-review             complete
 *    TODO ───────────────▶ IN_PROGRESS ──────────────▶ REVIEW ──────────────▶ DONE
 *      │                        │                          │                    │
 *      │                        │                          │  request-changes   │
 *      │                        │                          └──────┐             │
 *      │                        │  cancel                         ▼             │
 *      └──────cancel────────────┴──────────────────────▶ IN_PROGRESS            │
 *                               │                                               │
 *                               ▼                                   仅 Bug ─────┤
 *                           CANCELLED                                 verify    ▼
 *                                                                          VERIFIED（终态）
 *                                                            仅 Bug ──reopen──▶ REOPENED
 *                                                                                 │
 *                                                          start（仅 Bug）────────┤
 *                                                          cancel（仅 Bug）───────┘
 * </pre>
 *
 * <p><strong>为什么 {@code isTerminal()} 不接收 {@code taskType}</strong>
 * （{@code 01-module-design.md} §4.4.1）：若它随类型变化，
 * <strong>每一个</strong>过滤条件、每一个部分索引的 {@code WHERE}、每一个统计口径
 * 都要按类型分支。{@code VERIFIED} 对非 Bug 不可达（库层
 * {@code ck_task_verified_only_for_bug} 兜底），因此三元集合是安全的。
 */
public enum TaskStatus {

    /** 待办。 */
    TODO,

    /** 进行中。 */
    IN_PROGRESS,

    /** 待评审（已提交，等待评审人处理）。 */
    REVIEW,

    /** 已完成（{@code completed_at} 必有值）；对 Bug 不是终态（可 {@code verify} / {@code reopen}）。 */
    DONE,

    /** 已取消（终态，{@code cancelled_at} 与 {@code cancelled_reason} 必有值）。 */
    CANCELLED,

    /** 重新打开（<strong>仅 Bug</strong>；{@code reopened_at} 与 {@code reopen_reason} 必有值）。 */
    REOPENED,

    /** 已确认修复（<strong>终态，仅 Bug</strong>；{@code verified_at} 与 {@code verified_by_employee_id} 必有值）。 */
    VERIFIED;

    /**
     * 终态集合（<strong>全局一致，与 {@code taskType} 无关</strong>）。
     *
     * <p>与库层 {@code idx_task_due} 的部分索引条件
     * {@code status NOT IN ('DONE','CANCELLED','VERIFIED')} 必须一致：
     * 漏掉 {@code VERIFIED} 的话，已验证的 Bug 会永远留在「即将到期」列表里
     * ——<strong>不报错</strong>（{@code 01-module-design.md} §4.4.1）。
     */
    private static final Set<TaskStatus> TERMINAL = Set.of(DONE, CANCELLED, VERIFIED);

    /**
     * 是否终态：不可再流转。
     *
     * <p>{@code DONE} <strong>是</strong>终态，但<strong>仅对非 Bug</strong>——
     * 对 Bug 而言 {@code DONE} 可 {@code verify}（→ {@code VERIFIED}）
     * 或 {@code reopen}（→ {@code REOPENED}）。这些例外由
     * {@link com.nexora.task.domain.service.TaskStatusPolicy} 按类型判定，
     * 本方法只回答「这个状态在全局口径下算不算收口」。
     *
     * @return 终态返回 {@code true}
     */
    public boolean isTerminal() {
        return TERMINAL.contains(this);
    }

    /**
     * 是否只读（不可再编辑内容）。
     *
     * <p>{@code CANCELLED} 与 {@code VERIFIED} 是只读的；
     * {@code DONE} <strong>不是</strong>只读——Bug 还要 {@code verify} / {@code reopen}，
     * 而非 Bug 的 {@code DONE} 仍是「已完成但可被编辑」的过渡形态
     * （本模块<strong>不提供物理删除</strong>，完成不是终点）。
     *
     * @return 只读返回 {@code true}
     */
    public boolean readOnly() {
        return this == CANCELLED || this == VERIFIED;
    }

    /**
     * 是否已完成过（即「完成时间」这个历史事实应该存在）。
     *
     * <p>与库层 {@code ck_task_completed_consistency} 的<strong>集合蕴含</strong>
     * 同一语义：{@code DONE} 与 {@code VERIFIED} 都要求 {@code completed_at} 非空；
     * 反过来不成立（{@code DONE → REOPENED} 之后 {@code completed_at} 被<strong>清空</strong>，
     * 这是刻意的——重新打开后「完成过」这个事实由 {@code reopened_at} 承载）。
     *
     * @return 要求 {@code completedAt} 非空时返回 {@code true}
     */
    public boolean requiresCompletedStamp() {
        return this == DONE || this == VERIFIED;
    }
}
