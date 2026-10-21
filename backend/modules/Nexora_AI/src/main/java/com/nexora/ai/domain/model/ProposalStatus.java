package com.nexora.ai.domain.model;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.EnumSet;
import java.util.Set;

/**
 * SQL 提案状态（{@code 02} §3.3 —— **4 态，本模块唯一有演进的状态机**）。
 *
 * <pre>
 * PROPOSED ──execute──> EXECUTED
 *    │
 *    ├──reject──> REJECTED
 *    └──execute 失败──> FAILED
 * </pre>
 *
 * <h2>⚠️ 三个「终态不再动」的理由</h2>
 * <ul>
 *   <li>{@code EXECUTED} —— 已经跑过了，再跑就是**同一份数据读两次**（没必要，且会误导「影响了几行」）；</li>
 *   <li>{@code REJECTED} —— 人已经拒了。允许「反悔后执行」等于拒绝这个动作没有意义；</li>
 *   <li>{@code FAILED} —— 同一条 SQL 失败过就不该被自动重试（{@code 01} D2214）；
 *       要重跑请**重新生成提案**（那是新的一次模型调用，费用与风险都重新计）。</li>
 * </ul>
 */
public enum ProposalStatus {

    /** 已生成、未处置。 */
    PROPOSED,

    /** 已执行（⚠️ 必有 {@code executedRows}）。 */
    EXECUTED,

    /** 已拒绝。 */
    REJECTED,

    /** 执行失败。 */
    FAILED;

    /**
     * 允许的目标状态。
     *
     * @return 可转移集合
     */
    public Set<ProposalStatus> allowedTargets() {
        return this == PROPOSED
                ? EnumSet.of(EXECUTED, REJECTED, FAILED)
                : EnumSet.noneOf(ProposalStatus.class);
    }

    /**
     * 校验转换。
     *
     * @param target 目标状态
     * @throws NexoraException 非法（含自转换，409）
     */
    public void requireTransitionTo(ProposalStatus target) {
        if (target == null || this == target || !allowedTargets().contains(target)) {
            throw new NexoraException(
                    AiErrorCode.AI_ILLEGAL_TRANSITION,
                    "不允许从 " + this + " 转到 " + target);
        }
    }

    /**
     * 是否终态。
     *
     * @return {@code true} 表示不能再变
     */
    public boolean isTerminal() {
        return this != PROPOSED;
    }
}
