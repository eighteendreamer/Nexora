package com.nexora.billing.domain.model;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.EnumSet;
import java.util.Set;

/**
 * 订阅状态（{@code 02} §4.1 —— <b>5 态</b>）。
 *
 * <h2>⚠️⚠️ 三条最容易写错的规则</h2>
 * <ol>
 *   <li><b>终态不可离开</b>：{@code CANCELLED} / {@code EXPIRED} 是终态（要恢复 = 新订阅）；</li>
 *   <li>⚠️ <b>不能回到 {@code TRIALING}</b>（任何状态）—— 试用只有一次，
 *       否则「取消再试用」可以无限白嫖；</li>
 *   <li>⚠️ <b>自转换一律拒绝</b>（{@code X → X}）—— `MEMORY.md` 5.10：自转换最易漏，
 *       而且它看起来「无害」（幂等），但会让「改订」与「取消」在状态没变时静默成功。</li>
 * </ol>
 *
 * <p>⚠️ 转移表是**唯一实现**（聚合与测试都读它）—— 不要在聚合里再写一遍 {@code if}。
 */
public enum SubscriptionStatus {

    /** 试用中（首张账单未付）。 */
    TRIALING,

    /** 生效。 */
    ACTIVE,

    /** 逾期（有账单未付）。 */
    PAST_DUE,

    /** 已取消（终态）。 */
    CANCELLED,

    /** 已到期（终态）。 */
    EXPIRED;

    /**
     * 允许的目标状态（⚠️ 唯一实现）。
     *
     * @return 可转移到哪些状态
     */
    public Set<SubscriptionStatus> allowedTargets() {
        return switch (this) {
            case TRIALING -> EnumSet.of(ACTIVE, CANCELLED, EXPIRED);
            case ACTIVE -> EnumSet.of(PAST_DUE, CANCELLED);
            case PAST_DUE -> EnumSet.of(ACTIVE, CANCELLED, EXPIRED);
            // 终态：没有出口
            case CANCELLED, EXPIRED -> EnumSet.noneOf(SubscriptionStatus.class);
        };
    }

    /**
     * 校验一次状态转换。
     *
     * @param target 目标状态
     * @throws NexoraException 非法转换 / 自转换（409）
     */
    public void requireTransitionTo(SubscriptionStatus target) {
        if (target == null) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_ILLEGAL_TRANSITION, "目标状态不能为空");
        }
        if (this == target) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_ILLEGAL_TRANSITION,
                    "状态已经是 " + this + "（不允许自转换）");
        }
        if (!allowedTargets().contains(target)) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_ILLEGAL_TRANSITION,
                    "不允许从 " + this + " 转到 " + target + "（可转到：" + allowedTargets() + "）");
        }
    }

    /**
     * 是否终态。
     *
     * @return {@code true} 表示终态
     */
    public boolean isTerminal() {
        return this == CANCELLED || this == EXPIRED;
    }

    /**
     * 是否算「活跃」（⚠️ 部分唯一索引的谓词就是这三个）。
     *
     * @return {@code true} 表示占用「一个租户至多一个」的名额
     */
    public boolean isActive() {
        return this == TRIALING || this == ACTIVE || this == PAST_DUE;
    }
}
