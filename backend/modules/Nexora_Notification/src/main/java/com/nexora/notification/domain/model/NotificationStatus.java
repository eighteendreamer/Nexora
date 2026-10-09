package com.nexora.notification.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.domain.NotificationErrorCode;

/**
 * 通知的汇总状态（{@code 02-domain-model.md} §3.1）。
 *
 * <pre>
 * PENDING ──有投递开始──▶ DELIVERING
 *    │                        │
 *    │                        ├── 全部成功 ──────▶ DELIVERED（终态）
 *    │                        ├── 有成功有失败 ──▶ PARTIAL  （终态）
 *    │                        └── 全部失败 ──────▶ FAILED   （终态）
 *    └── 无投递行需要投（全部渠道被偏好拦掉）──▶ DELIVERED
 * </pre>
 *
 * <h2>⚠️ 它是<u>派生</u>状态，但被物化</h2>
 * <ul>
 *   <li>派生的理由：它的值<strong>完全由投递行决定</strong>，没有自己的语义；</li>
 *   <li>物化的理由：列表页要按状态筛选与排序，纯派生需要 {@code JOIN + 聚合}；</li>
 *   <li>⚠️ <strong>防漂移</strong>：<strong>只有</strong>「投递行到达终态」或
 *       「确认无投递行需要投」这两个时刻，由 {@link Notification#recomputeStatus} 整体重算 ——
 *       <strong>不允许任何别处直接改它</strong>（{@code 02} §3.1）。</li>
 * </ul>
 *
 * <h2>⚠️ {@code DELIVERED} 的语义是「本模块处理完毕」，<u>不等于</u>「用户收到了」</h2>
 * <p>因此 {@link Notification} 另有一列 {@code suppressedCount}（被偏好拦掉的渠道数）——
 * 让界面能说清「<strong>你关掉了邮件，所以只发了站内信</strong>」（{@code 02} §3.4）。
 */
public enum NotificationStatus {

    /** 已接收，尚未开始投递。 */
    PENDING,

    /** 至少一条投递行已开始（进入 {@code SENDING}）。 */
    DELIVERING,

    /** 处理完毕：全部投递成功，或<strong>没有任何需要投的渠道</strong>（全部被偏好拦掉）。 */
    DELIVERED,

    /** 处理完毕：部分渠道成功、部分失败。 */
    PARTIAL,

    /** 处理完毕：全部渠道失败。 */
    FAILED;

    /**
     * 校验是否可以流转到目标状态（<strong>状态机的唯一实现</strong>）。
     *
     * <p>与 M07/M08/M09 的 {@code uploadStatus} 同一形状：
     * <strong>先校验、后副作用</strong> —— 本方法只做校验，
     * 调用方（聚合）在校验通过后才改字段（{@code 02} §8.1）。
     *
     * <h2>⚠️ 为什么 {@code PENDING → DELIVERED} 是<u>合法</u>的</h2>
     * <p>当<strong>所有渠道都被用户偏好关掉</strong>时，一条投递行都不会产生 ——
     * 此时「本模块已处理完（无人接收）」是<strong>事实</strong>。
     * ⚠️ 这条边<strong>不是「跳步」</strong>：跳步的判据是「没发就说到发了」，
     * 而这里<strong>本来就没有要发的东西</strong>（{@code 02} §3.4）。
     *
     * <p>⚠️ 但 {@code PENDING → PARTIAL} / {@code PENDING → FAILED} <strong>非法</strong> ——
     * 一条投递都没发生，不可能「部分成功」或「全部失败」。
     *
     * @param target 目标状态
     * @throws NexoraException 流转非法
     */
    public void requireTransitionTo(NotificationStatus target) {
        if (target == null) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_STATUS_INVALID, "目标状态不可为空");
        }
        boolean allowed = switch (this) {
            case PENDING -> target == DELIVERING || target == DELIVERED;
            case DELIVERING -> target == DELIVERED || target == PARTIAL || target == FAILED;
            case DELIVERED, PARTIAL, FAILED -> false;
        };
        if (!allowed) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_STATUS_INVALID,
                    "通知状态不允许从 " + this + " 流转到 " + target);
        }
    }

    /**
     * 是否终态。
     *
     * @return {@code DELIVERED} / {@code PARTIAL} / {@code FAILED} 返回 {@code true}
     */
    public boolean isTerminal() {
        return this == DELIVERED || this == PARTIAL || this == FAILED;
    }

    /**
     * 是否可送达（收件箱里可读）。
     *
     * <p>⚠️ {@code DELIVERED} 与 {@code PARTIAL} 都可能意味着「站内信发出去了」，
     * 因此<strong>不能用它判断「用户能不能看到」</strong> ——
     * 那要看投递行里 {@code IN_APP} 那一条的状态。
     *
     * @return {@code DELIVERED} 返回 {@code true}
     */
    public boolean delivered() {
        return this == DELIVERED;
    }
}
