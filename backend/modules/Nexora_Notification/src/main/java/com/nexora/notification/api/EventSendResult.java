package com.nexora.notification.api;

import java.util.List;

/**
 * 「按事件码发送」的结果（{@code NotificationFacade.sendByEvent}）。
 *
 * <h2>⚠️⚠️ 它<u>不</u>抛异常 —— 失败用<u>返回值</u>表达</h2>
 * <p>与 {@code send(...)} <strong>刻意不同</strong>：后者是<strong>交互式</strong>调用
 * （用户在界面上点了「发一条」），失败就该让他看见；
 * 而 {@link NotificationFacade#sendByEvent} 的调用方是<strong>后台任务</strong>
 * （例如 M12 的告警投递）—— 它<strong>没有人可以接住异常</strong>，
 * 而「抛出去」的后果是<strong>整批投递中止</strong>
 * （{@code MEMORY.md} 4.17：端口要把「世界的复杂性」收敛成一种形状）。
 *
 * <h2>⚠️ 「配置缺失」与「有意停用」必须分得开</h2>
 * <table border="1">
 *   <caption>五种结果</caption>
 *   <tr><th>状态</th><th>含义</th><th>运维要做什么</th></tr>
 *   <tr><td>{@link Status#SENT}</td><td>全部收件人都发出去了</td><td>—</td></tr>
 *   <tr><td>{@link Status#PARTIALLY_SENT}</td>
 *       <td>部分成功（例如某个收件人的模板渲染失败）</td>
 *       <td>看日志里的 {@code failedCount}</td></tr>
 *   <tr><td>{@link Status#NO_WORKFLOW}</td>
 *       <td>这个事件<strong>根本没配工作流</strong></td>
 *       <td>配一个（否则这个事件永远不通知）</td></tr>
 *   <tr><td>{@link Status#DISABLED}</td>
 *       <td>工作流<strong>有意停用</strong></td>
 *       <td>什么都不用做 —— 这是**预期行为**</td></tr>
 *   <tr><td>{@link Status#RECIPIENTS_MISSING}</td>
 *       <td>⚠️⚠️ 工作流<strong>启用着但没有收件人</strong></td>
 *       <td>⚠️ <strong>这是配置错误</strong> —— 不配收件人 = 通知静默地没人收到</td></tr>
 * </table>
 * <p>⚠️ <strong>把它们合成一个「没发出去」会让上面最后一行彻底消失</strong> ——
 * 而它正是<strong>唯一需要人去修</strong>的那一行。
 *
 * @param status          结果状态
 * @param recipientCount  工作流配了几个收件人
 * @param sentCount       实际成功发出几条
 * @param failedCount     失败几条
 * @param notificationIds 成功发出的通知标识（便于排查）
 */
public record EventSendResult(
        Status status,
        int recipientCount,
        int sentCount,
        int failedCount,
        List<Long> notificationIds) {

    /** 结果状态。 */
    public enum Status {

        /** 全部收件人都发出去了。 */
        SENT,

        /** 部分成功（至少一条成功、至少一条失败）。 */
        PARTIALLY_SENT,

        /**
         * ⚠️ <strong>全部收件人都失败了</strong>（试过了，一个都没成）。
         *
         * <p>⚠️ 它与 {@link #NO_WORKFLOW} / {@link #DISABLED} / {@link #RECIPIENTS_MISSING}
         * <strong>不是一回事</strong>：那三种是「<strong>根本没试</strong>」，
         * 而这一种是「<strong>试了，全挂了</strong>」——
         * 前者要改配置，后者要查投递链路（{@code MEMORY.md} 4.17 的同族判据：
         * 「<strong>我连得上</strong>」与「<strong>它开着</strong>」是两个事实）。
         */
        FAILED,

        /** 这个事件没有配工作流。 */
        NO_WORKFLOW,

        /** 工作流已停用（<strong>有意为之</strong>，不是错误）。 */
        DISABLED,

        /**
         * ⚠️⚠️ 工作流<strong>启用着但没有收件人</strong> —— <strong>配置错误</strong>。
         *
         * <p>⚠️ 它<strong>不</strong>等同于「发给了零个人然后静默成功」——
         * 那正是本项目最讨厌的一类缺陷（{@code V2002} 的注释里有完整论证）。
         */
        RECIPIENTS_MISSING
    }

    /**
     * 造一个「没有工作流」的结果。
     *
     * @return 结果
     */
    public static EventSendResult noWorkflow() {
        return new EventSendResult(Status.NO_WORKFLOW, 0, 0, 0, List.of());
    }

    /**
     * 造一个「工作流已停用」的结果。
     *
     * @return 结果
     */
    public static EventSendResult disabled() {
        return new EventSendResult(Status.DISABLED, 0, 0, 0, List.of());
    }

    /**
     * 造一个「启用着但没配收件人」的结果。
     *
     * @return 结果
     */
    public static EventSendResult recipientsMissing() {
        return new EventSendResult(Status.RECIPIENTS_MISSING, 0, 0, 0, List.of());
    }

    /**
     * 是否<strong>至少发出了一条</strong>。
     *
     * @return 成功或部分成功时返回 {@code true}
     */
    public boolean deliveredSomething() {
        return status == Status.SENT || status == Status.PARTIALLY_SENT;
    }
}
