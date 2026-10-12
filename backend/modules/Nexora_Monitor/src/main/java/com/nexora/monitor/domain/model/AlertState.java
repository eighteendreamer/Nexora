package com.nexora.monitor.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.monitor.domain.MonitorErrorCode;

/**
 * 告警状态机（{@code 02-domain-model.md} §五，**4 态 13 条转换**）。
 *
 * <pre>
 *                     ┌──────────────── 连续 N 次不满足 ────────────────┐
 *                     ▼                                                  │
 * OK ──(1 次不满足)──▶ PENDING ──(继续不满足)──▶ FIRING ──(恢复)──▶ RESOLVED
 *  ▲                     │                                              │
 *  └──(中途恢复：撤销)────┘                                              │
 *  └───────────────────────────(RESOLVED → OK)─────────────────────────┘
 * </pre>
 *
 * <h2>⚠️⚠️ 自转换的合法性<u>与 M20 刻意相反</u></h2>
 * <ul>
 *   <li>{@code PENDING → PENDING} <strong>合法</strong> —— 连续不满足的第 2..N−1 次；</li>
 *   <li>{@code FIRING → FIRING} <strong>合法</strong> —— 沉默期内刷新状态；</li>
 *   <li>⚠️ {@code RESOLVED → RESOLVED} <strong>非法</strong> —— 它是「一个已经收尾的事实」。</li>
 * </ul>
 * <p>⚠️ M20 的 {@code NotificationStatus} <strong>禁止</strong>一切自转换 ——
 * <strong>不要照抄</strong>。判据：<strong>逐个状态问「它能不能持续」</strong>。
 *
 * <h2>⚠️ 两条「看起来可省」的非法边</h2>
 * <ul>
 *   <li>{@code OK → FIRING} <strong>非法</strong> —— 必须经 {@code PENDING}，
 *       否则<strong>去抖没有落点</strong>（{@code consecutiveBreaches = 1} 时也走两步）；</li>
 *   <li>{@code FIRING → OK} <strong>非法</strong> —— 必须先到 {@code RESOLVED}，
 *       否则<strong>恢复通知发不出去</strong>（那正是运维最需要的一条）。</li>
 * </ul>
 */
public enum AlertState {

    /** 正常。 */
    OK,

    /** <strong>已经有一次不满足，但还没到阈值</strong>（去抖窗口内）。 */
    PENDING,

    /** <strong>已触发</strong>（通知已发）。 */
    FIRING,

    /** <strong>曾触发过、现在恢复了</strong>（⚠️ 与 {@code OK} <u>不是</u>一回事 —— 见下）。 */
    RESOLVED;

    /**
     * 校验是否可以流转到目标状态（<strong>状态机的唯一实现</strong>）。
     *
     * <p>与 M07/M08/M09/M20 同一形状：<strong>先校验、后副作用</strong> ——
     * 本方法只做校验，调用方在校验通过后才改字段。
     *
     * @param target 目标状态
     * @throws NexoraException 目标为空，或该转换非法
     */
    public void requireTransitionTo(AlertState target) {
        if (target == null) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_ALERT_STATE_INVALID, "目标状态不可为空");
        }
        boolean allowed = switch (this) {
            // ⚠️ PENDING 的自转换合法（持续不满足）
            case OK -> target == PENDING;
            case PENDING -> target == OK || target == PENDING || target == FIRING;
            // ⚠️ FIRING 的自转换合法（沉默期内刷新）
            case FIRING -> target == FIRING || target == RESOLVED;
            // ⚠️ RESOLVED 的自转换**非法**（它是「已收尾的事实」）
            case RESOLVED -> target == OK || target == PENDING;
        };
        if (!allowed) {
            throw new NexoraException(
                    MonitorErrorCode.MONITOR_ALERT_STATE_INVALID,
                    "告警状态不允许从 " + this + " 流转到 " + target);
        }
    }

    /**
     * 是否为<strong>需要通知</strong>的「刚触发」转换。
     *
     * @param target 目标状态
     * @return 只有 {@code PENDING → FIRING} 返回 {@code true}
     */
    public boolean firesOn(AlertState target) {
        return this == PENDING && target == FIRING;
    }

    /**
     * 是否为<strong>需要通知</strong>的「刚恢复」转换。
     *
     * @param target 目标状态
     * @return 只有 {@code FIRING → RESOLVED} 返回 {@code true}
     */
    public boolean resolvesOn(AlertState target) {
        return this == FIRING && target == RESOLVED;
    }
}
