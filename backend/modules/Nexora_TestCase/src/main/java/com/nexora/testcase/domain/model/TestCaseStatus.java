package com.nexora.testcase.domain.model;

import java.util.Set;

/**
 * 测试用例状态（<strong>四态</strong>）。
 *
 * <pre>
 *              ┌──────────────────┐
 *              │                  ▼
 *  DRAFT ──────▶ ACTIVE ◀────── DEPRECATED
 *    │             │                 │
 *    └─────────────┴─────────────────┴──────▶ ARCHIVED（终态）
 * </pre>
 *
 * <p>依据 {@code 02-domain-model.md} §3.1。合法边 **6 条**，
 * 非法组合 **10 种**（4 × 4 − 6，含自环）。
 *
 * <p><strong>为什么只有四态</strong>：§19 的业务清单里没有「测试用例的审批流」
 * （那是 M07 需求的事），因此不需要 {@code SUBMITTED} / {@code REVIEWING} 这类
 * 中间态。{@code DRAFT → ACTIVE} 是一个**内容完整性检查**
 * （至少 1 个步骤且每步有预期结果，见 {@link #requiresStepsToActivate()}），
 * 不是审批。
 *
 * <p><strong>{@code DEPRECATED} 不是终态</strong>（{@code 01-module-design.md} §4.6）：
 * 「过时的用例在需求回归时被重新启用」是真实场景，
 * 因此 {@code DEPRECATED → ACTIVE} 是合法边。
 * 同理 <strong>{@code DRAFT → DEPRECATED} 是非法边</strong>：
 * {@code DEPRECATED} 的语义是「曾经生效过，现在过时了」，
 * 一条从未生效的草稿<strong>不能被称为「过时」</strong>——
 * 它只能是「弃稿」（{@code DRAFT → ARCHIVED}）。
 * 这是一条容易随手加上去的流转，但它会让 {@code DEPRECATED} 的含义失真。
 */
public enum TestCaseStatus {

    /** 草稿。可自由编辑，不计入「生效的用例」。 */
    DRAFT,

    /** 生效。可以被 M13 的覆盖率统计与将来的人工执行计划引用。 */
    ACTIVE,

    /** 已过时（曾经生效过）。**不是终态**——可被重新启用。 */
    DEPRECATED,

    /** 已归档。**唯一的终态**，任何流转都不允许。 */
    ARCHIVED;

    /**
     * 终态集合（<strong>只有一个元素</strong>）。
     *
     * <p>{@code DEPRECATED} <strong>不在</strong>这里——见类注释。
     */
    private static final Set<TestCaseStatus> TERMINAL = Set.of(ARCHIVED);

    /**
     * 是否为终态。
     *
     * <p><strong>与 {@link #isEditable()} 回答不同的问题</strong>：
     * 本方法回答「能不能再流转」，{@code isEditable} 回答「能不能改内容」。
     * 对 {@code DEPRECATED} 二者给出不同答案（不是终态，但仍然可编辑）——
     * <strong>这不是矛盾，是两个独立的判断</strong>。
     *
     * @return 终态返回 {@code true}
     */
    public boolean isTerminal() {
        return TERMINAL.contains(this);
    }

    /**
     * 该状态下<strong>内容</strong>是否可改。
     *
     * <p>边界只有 {@code ARCHIVED} 一个。**刻意不给 {@code DEPRECATED} 加限制**：
     * 「已过时所以不能改」是直觉，但它会让「给一条过时用例补一句为什么过时」
     * 变成不可能。
     *
     * @return 可编辑返回 {@code true}
     */
    public boolean isEditable() {
        return this != ARCHIVED;
    }

    /**
     * 流转到本状态时是否要求「至少 1 个步骤且每步有预期结果」。
     *
     * <p>{@code ACTIVE} 的两条入边（{@code DRAFT → ACTIVE}、
     * {@code DEPRECATED → ACTIVE}）都要满足这个前置条件
     * （{@code 02-domain-model.md} §3.2 的第 1 与第 5 行）。
     * 把判据放在状态上而不是边上，是因为「能生效的用例必须有步骤」
     * 是 {@code ACTIVE} 的语义，而不是某条边的特例。
     *
     * @return 需要步骤返回 {@code true}
     */
    public boolean requiresStepsToActivate() {
        return this == ACTIVE;
    }

    /**
     * 该状态是否表示「生效中」（可被覆盖率统计引用）。
     *
     * @return {@code ACTIVE} 返回 {@code true}
     */
    public boolean isEffective() {
        return this == ACTIVE;
    }
}
