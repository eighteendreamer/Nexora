package com.nexora.requirement.domain.model;

/**
 * 需求状态（8 态）。
 *
 * <p><strong>状态机不在本枚举里实现</strong>：枚举只提供<strong>分类判断</strong>，
 * 完整的流转表在 {@link com.nexora.requirement.domain.service.RequirementStatusPolicy}
 * （决策 D39）。理由：M06 的 {@code ProjectRole} 枚举带 {@code atLeast} 是因为它是
 * <strong>等级</strong>（有序比较）；而需求的 8 态是<strong>图</strong>（有分支），
 * 把流转表放进枚举会让枚举变成一个「规则表容器」，既不便测试也不便阅读。
 *
 * <pre>
 *                   submit                start-review
 *    DRAFT ──────────────▶ SUBMITTED ──────────────▶ REVIEWING
 *                             │  │                     │  │
 *                             │  │  approve            │  │  approve
 *                             │  └──────────┐          │  │
 *                             │  reject     ▼          │  ▼
 *                             └────────▶ APPROVED ◀────┘
 *                                  │   ▲
 *                     start        │   │  reopen（二次确认）
 *                                  ▼   │
 *                            IN_PROGRESS
 *                                  │   ▲
 *                     complete     │   │  reopen（二次确认）
 *                                  ▼   │
 *                                 DONE
 *
 *    REJECTED ──resubmit──▶ SUBMITTED
 *
 *    除 DONE / CANCELLED 外的六态 ──cancel（二次确认）──▶ CANCELLED（终态）
 * </pre>
 */
public enum RequirementStatus {

    /** 草稿：{@code project_id} 可以为空，只有创建者可见。 */
    DRAFT,

    /** 已提交，等待评审。 */
    SUBMITTED,

    /** 评审中（评审人已接单）。 */
    REVIEWING,

    /** 已驳回（{@code reject_reason} 必填），可重新提交。 */
    REJECTED,

    /** 已批准（{@code approved_at} 必有值），可开始实现。 */
    APPROVED,

    /** 实现中。 */
    IN_PROGRESS,

    /** 已完成（{@code completed_at} 必有值）；完成前要求全部子需求终态。 */
    DONE,

    /** 已取消（终态，{@code cancelled_at} 与 {@code cancelled_reason} 必有值）。 */
    CANCELLED;

    /**
     * 是否终态：不可再流转。
     *
     * <p>只有 {@code CANCELLED} 是终态。{@code DONE} <strong>不是</strong>终态——
     * 它可以 {@code reopen} 回到 {@code IN_PROGRESS}（二次确认）。
     *
     * @return 终态返回 {@code true}
     */
    public boolean isTerminal() {
        return this == CANCELLED;
    }

    /**
     * 是否已进入评审流程（用于「提交后必须有关联项目」的判定）。
     *
     * @return 非 {@code DRAFT} 返回 {@code true}
     */
    public boolean isPostDraft() {
        return this != DRAFT;
    }

    /**
     * 内容是否只读。
     *
     * <p>{@code DONE} 与 {@code CANCELLED} 是只读状态：写接口被拒
     * （{@code REQUIREMENT_STATUS_TRANSITION_INVALID}），但评论 / 附件<strong>仍可查看</strong>
     * （{@code 01-module-design.md} §9）。
     *
     * @return 只读返回 {@code true}
     */
    public boolean readOnly() {
        return this == DONE || this == CANCELLED;
    }

    /**
     * 是否已经批准过（即「批准时间」这个历史事实应该存在）。
     *
     * <p>与库层 {@code ck_requirement_approved_required} 的<strong>单向蕴含</strong>同一语义：
     * 这三个状态要求 {@code approved_at} 非空；反过来不成立
     * （{@code APPROVED → CANCELLED} 之后 {@code approved_at} 仍然保留）。
     *
     * @return 要求 {@code approved_at} 非空时返回 {@code true}
     */
    public boolean requiresApprovalStamp() {
        return this == APPROVED || this == IN_PROGRESS || this == DONE;
    }
}
