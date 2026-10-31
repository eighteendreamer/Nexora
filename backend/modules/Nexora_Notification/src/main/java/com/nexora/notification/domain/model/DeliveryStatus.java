package com.nexora.notification.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.domain.NotificationErrorCode;

/**
 * 单次投递的状态（{@code 02-domain-model.md} §3.2）。
 *
 * <pre>
 * （新建时直接 SUPPRESSED —— 被偏好拦掉，见 O-50；它不在这张图的任何一条边上）
 * PENDING ──claim──▶ SENDING ──成功──▶ DELIVERED（终态）
 *    ▲                 │
 *    │                 ├── 失败且 attempt &lt; max ──▶ PENDING（重试）
 *    └─────────────────┤
 *                      └── 失败且 attempt ≥ max ──▶ FAILED（终态）
 * </pre>
 *
 * <h2>⚠️ {@code SENDING} 是「已记账、正在发」（{@code 01} D103）</h2>
 * <p>它的存在就是为了让「崩溃后重扫」<strong>不会重复发送</strong>：
 * 投递前先把本行置 {@code SENDING}，<strong>再</strong>调 provider。
 * 进程在「已发出、未标记」之间崩溃时，下次扫描会看到 {@code SENDING} ——
 * 要么等回收阈值把它放回 {@code PENDING}，要么人工处理，
 * <strong>而不是再发一次</strong>。
 *
 * <blockquote>
 * ⚠️ <strong>判据：不可逆的副作用要「先记账后执行」；可补偿的失败要「先执行后记账」。</strong>
 * 发信不可逆（收件人已经看到了）→ 宁可<strong>漏发</strong>（可补），
 * 不可<strong>重复发送</strong>（无法撤销）。
 * </blockquote>
 *
 * <h2>⚠️ 库层只管「形状」，转换由本枚举管（{@code 03} §三）</h2>
 * <p>{@code V2000} 的 CHECK <strong>看不到旧值</strong> ——
 * 因此 {@code DELIVERED → SENDING} 这种<strong>回退</strong>在库层<strong>拦不住</strong>（已实测）。
 * 状态机<strong>全在领域层</strong>，与 M07/M08/M09 的分工一致。
 */
public enum DeliveryStatus {

    /** 待投递（新建，或失败后待重试）。 */
    PENDING,

    /** 已领取、正在发（⚠️ 见类注释：它是幂等的关键）。 */
    SENDING,

    /** 已送达（终态）。 */
    DELIVERED,

    /** 已失败且<strong>用尽尝试次数</strong>（终态）。 */
    FAILED,

    /**
     * <strong>被用户偏好拦掉，从未尝试投递</strong>（终态，O-50）。
     *
     * <h2>⚠️ 为什么必须是独立状态，而不是「不建行」或「DELIVERED」</h2>
     *
     * <table border="1">
     *   <caption>三个候选</caption>
     *   <tr><th>做法</th><th>后果</th></tr>
     *   <tr><td><b>不建行</b>（旧实现）</td>
     *       <td>「用户说没收到」在数据里<b>查不到原因</b> —— 投递日志的意义就是回答这个</td></tr>
     *   <tr><td>置 <b>DELIVERED</b></td>
     *       <td><b>说谎</b>：一行都没发出去，却记为「已送达」；且与「真的送达了」在数据上无法区分</td></tr>
     *   <tr><td>置 <b>FAILED</b></td>
     *       <td>把<b>用户自己的选择</b>记成系统故障，会污染失败率与告警</td></tr>
     * </table>
     *
     * <p>因此单列一个终态，并用 {@code suppressed_reason} 说明「为什么没发」。
     *
     * <h2>⚠️ 它只能由「新建」产生，<u>没有任何边迁入</u></h2>
     *
     * <p>「没打算投」是<strong>创建时</strong>的决定，不是投递过程中的一次状态变化。
     * 若允许 {@code PENDING → SUPPRESSED}，就等于允许「排队之后被悄悄取消」——
     * 而那会让「被偏好拦掉」与「被取消」在数据里混成一种。
     */
    SUPPRESSED;

    /**
     * 校验是否可以流转到目标状态（<strong>状态机的唯一实现</strong>）。
     *
     * <p>⚠️ 下表就是 {@code 02-domain-model} §3.3 的「非法转换清单」——
     * <strong>那张表是用例清单</strong>，逐条对应一条测试。
     *
     * <table border="1">
     *   <caption>合法边</caption>
     *   <tr><th>from</th><th>to</th><th>含义</th></tr>
     *   <tr><td>{@code PENDING}</td><td>{@code SENDING}</td><td>正常领取</td></tr>
     *   <tr><td>{@code SENDING}</td><td>{@code DELIVERED}</td><td>发送成功</td></tr>
     *   <tr><td>{@code SENDING}</td><td>{@code PENDING}</td><td>失败但<strong>未超上限</strong>（重试）</td></tr>
     *   <tr><td>{@code SENDING}</td><td>{@code FAILED}</td><td>失败且<strong>已达上限</strong></td></tr>
     * </table>
     *
     * @param target 目标状态
     * @throws NexoraException 流转非法
     */
    public void requireTransitionTo(DeliveryStatus target) {
        if (target == null) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_DELIVERY_STATUS_INVALID, "目标状态不可为空");
        }
        boolean allowed = switch (this) {
            // ⚠️ PENDING → DELIVERED / FAILED 都是「跳步」：
            //    没经过 SENDING = 没发就说到发了（02 §3.3）
            case PENDING -> target == SENDING;
            // ⚠️ SENDING → SENDING 非法：那是**并发重复领取**，会让同一条被发两次
            case SENDING -> target == DELIVERED || target == PENDING || target == FAILED;
            // ⚠️ 三个终态都不允许再迁：DELIVERED 是单向的事实；
            //    而 FAILED → PENDING 会让「重试上限」形同虚设（扫描任务永远重试）
            //    —— 人工重发**必须是新的一行**，这样「被发过几次」在数据里看得出来；
            //    SUPPRESSED 是「从未尝试」，更不可能变成「投过了」
            case DELIVERED, FAILED, SUPPRESSED -> false;
        };
        if (!allowed) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_DELIVERY_STATUS_INVALID,
                    "投递状态不允许从 " + this + " 流转到 " + target);
        }
    }

    /**
     * 失败之后该去哪个状态（<strong>重试上限规则的唯一实现</strong>）。
     *
     * <p>⚠️ 抽出来是为了让「重试上限」<strong>只有一份实现</strong> ——
     * 让调用方自己写 {@code attempt < max ? PENDING : FAILED} 会有第二份。
     *
     * <p>⚠️ 与库层 {@code ck_..._failed_shape}（{@code FAILED ⟹ attempt_count ≥ max_attempts}）
     * <strong>方向一致</strong>：库层拦「FAILED 却没试够」，本方法保证「试够了才是 FAILED」。
     *
     * @param attemptCount 已尝试次数（<strong>含本次</strong>）
     * @param maxAttempts  上限
     * @return {@code attemptCount < maxAttempts} 时为 {@code PENDING}（重试），否则 {@code FAILED}
     * @throws NexoraException 当前状态不是 {@code SENDING}，或次数不在合法范围
     */
    public DeliveryStatus nextAfterFailure(int attemptCount, int maxAttempts) {
        if (this != SENDING) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_DELIVERY_STATUS_INVALID,
                    "只有 SENDING 才谈得上「失败之后」，当前：" + this);
        }
        if (maxAttempts <= 0) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_DELIVERY_STATUS_INVALID,
                    "重试上限必须为正数，实际：" + maxAttempts);
        }
        if (attemptCount <= 0 || attemptCount > maxAttempts) {
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_DELIVERY_STATUS_INVALID,
                    "已尝试次数必须在 1.." + maxAttempts + " 之内，实际：" + attemptCount);
        }
        return attemptCount < maxAttempts ? PENDING : FAILED;
    }

    /**
     * 是否终态。
     *
     * @return {@code DELIVERED} / {@code FAILED} / {@code SUPPRESSED} 返回 {@code true}
     */
    public boolean isTerminal() {
        return this == DELIVERED || this == FAILED || this == SUPPRESSED;
    }
}
