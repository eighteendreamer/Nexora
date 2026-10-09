package com.nexora.notification.api;

/**
 * 通知门面（{@code 01-module-design} §一）—— 本模块对外的<strong>唯一写入口</strong>。
 *
 * <h2>⚠️ 它<u>只</u>做一件事：接收一条通知，之后由本模块自己投递</h2>
 * <p>调用方拿到返回值就<strong>结束</strong>了 —— 投递是<strong>本模块的定时任务</strong>的事
 * （{@code 01} D102）。
 *
 * <h2>⚠️⚠️ 为什么投递不在这里同步做</h2>
 * <table border="1">
 *   <caption>若在调用方的事务里同步发</caption>
 *   <tr><th>后果</th></tr>
 *   <tr><td>调用方的<strong>事务</strong>会被外部调用拉长 —— 一次 SMTP 超时会把业务事务拖到超时</td></tr>
 *   <tr><td>失败后<strong>要重试</strong>，而同步路径里<strong>没有「重试」的位置</strong></td></tr>
 *   <tr><td>多渠道<strong>扇出</strong>时，一个渠道慢会阻塞另一个</td></tr>
 * </table>
 * <p>⚠️ <strong>代价</strong>：投递有延迟（最坏 = 扫描间隔）。
 * <strong>这是刻意的</strong> —— 投递不该由调用方的请求线程承担。
 *
 * <h2>⚠️ 失败语义：<u>校验</u>失败立刻抛，<u>投递</u>失败延后</h2>
 * <table border="1">
 *   <caption>两类失败</caption>
 *   <tr><th>情形</th><th>行为</th></tr>
 *   <tr><td>模板不存在 / 已停用</td><td>⚠️ <strong>立刻抛</strong>（404 / 409）——
 *       那是<strong>配置错误</strong>，调用方必须知道</td></tr>
 *   <tr><td>变量缺失（渲染后仍残留占位符）</td><td>⚠️ <strong>立刻抛</strong>（400）</td></tr>
 *   <tr><td>渠道没有可用的 Provider</td><td>⚠️ <strong>立刻抛</strong>（409）——
 *       不要「静默丢掉一个渠道」</td></tr>
 *   <tr><td>投递时 provider <strong>连不上</strong></td><td>✅ <strong>不抛</strong> ——
 *       投递行停在 {@code PENDING}，由定时任务重试（{@code 01} D107）</td></tr>
 * </table>
 *
 * <h2>⚠️ 事务边界</h2>
 * <p>本方法<strong>自带事务</strong>：通知行与它的投递行<strong>要么都在、要么都不在</strong> ——
 * 只落通知不落投递会让它<strong>永远停在 {@code PENDING}</strong>
 * （而那是「看起来正常、实际永远发不出去」的最坏形态）。
 */
public interface NotificationFacade {

    /**
     * 接收一条通知（落库为 {@code PENDING}，投递延后）。
     *
     * @param tenantId 租户标识（⚠️ <strong>显式传</strong>：调用方可能在自己的上下文里，
     *                 显式传让它无法误用「我的租户」）
     * @param request  请求（模板码 + 变量 + 收件人 + 可选渠道）
     * @return 通知标识（调用方据此关联，也可用来查投递日志）
     */
    long send(long tenantId, NotificationRequest request);
}
