package com.nexora.project.domain.model;

/**
 * 里程碑状态。
 *
 * <p><strong>{@code COMPLETED} 允许回退为 {@code OPEN}</strong>（领域不变式 2）：
 * 里程碑常被「提前庆祝」后又发现没做完，禁止回退会让人不敢点完成——
 * 而「不敢点完成」比「点了又撤回」更糟，因为它让状态字段失去信息量。
 *
 * <p>这与迭代的 {@code COMPLETED}（终态不可回退）<strong>刻意不同</strong>：
 * 迭代是时间盒（关闭即事实），里程碑是目标节点（可以反复判定）。
 */
public enum MilestoneStatus {

    /** 未完成。 */
    OPEN,

    /** 已完成（可回退为 {@link #OPEN}）。 */
    COMPLETED
}
