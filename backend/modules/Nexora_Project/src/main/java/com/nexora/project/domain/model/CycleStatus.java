package com.nexora.project.domain.model;

/**
 * 迭代（Sprint / Cycle）状态。
 *
 * <pre>
 * PLANNED ──▶ ACTIVE ──▶ COMPLETED
 *    ▲           │
 *    └───────────┘   （ACTIVE 可回退为 PLANNED，仅当尚未关闭）
 * </pre>
 *
 * <p><strong>{@code COMPLETED} 是终态，不可回退</strong>：迭代一旦关闭，
 * 它承载的「这一段时间盒结束了」是既成事实；允许重开会让「关闭迭代」这个动作
 * 失去意义，而 M08 的迭代看板会跟着摇摆。
 *
 * <p><strong>「同一项目同时只有一个 {@code ACTIVE} 迭代」不由本枚举表达</strong>：
 * 那是一条跨行的约束，用库层的部分唯一索引 {@code uk_project_cycle_active} 强制。
 * 应用层「先查后写」在并发下会漏（两个请求都查到 0 个 ACTIVE）。
 */
public enum CycleStatus {

    /** 已计划，尚未开始。 */
    PLANNED,

    /** 进行中。同一项目同时只能有一个。 */
    ACTIVE,

    /** 已关闭（终态）。 */
    COMPLETED;

    /**
     * 是否为终态。
     *
     * @return {@code COMPLETED} 返回 {@code true}
     */
    public boolean terminal() {
        return this == COMPLETED;
    }
}
