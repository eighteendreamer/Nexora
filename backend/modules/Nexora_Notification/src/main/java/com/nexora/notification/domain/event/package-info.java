/**
 * Nexora_Notification 领域事件，同时作为<strong>跨模块的集成事件契约</strong>对外暴露。
 *
 * <p>实施文档 §4.2 允许模块间通过 Domain Event 通信，因此本包声明为
 * {@link org.springframework.modulith.NamedInterface}。订阅方只能依赖本包中的事件类型，
 * 不得引用 {@code domain.model} / {@code domain.port} / {@code domain.service} ——
 * 后者要经 {@code api} 包的 {@link com.nexora.notification.api.NotificationFacade}。
 *
 * <h2>事件清单（<strong>恰好 2 个</strong>）</h2>
 * <table border="1">
 *   <caption>发布的事件</caption>
 *   <tr><th>#</th><th>事件</th><th>触发</th><th>预期订阅方</th></tr>
 *   <tr><td>1</td><td>{@link com.nexora.notification.domain.event.NotificationCreatedEvent}</td>
 *       <td>一条通知被接收（落库为 {@code PENDING}）</td>
 *       <td><strong>无</strong>（调用方当前为零，见 {@code 00-scope} §二）</td></tr>
 *   <tr><td>2</td><td>{@link com.nexora.notification.domain.event.NotificationCompletedEvent}</td>
 *       <td><strong>所有投递首次到达终态</strong></td>
 *       <td><strong>无</strong>（同上）</td></tr>
 * </table>
 *
 * <p>⚠️ <strong>「预期订阅方」是建议而不是契约</strong>（{@code 06-event-contract.md} §四）——
 * 订阅方必须自己核实要不要订阅。⚠️ 特别是 M12 Monitor 开工时<strong>必须自己确认</strong>
 * 「告警走本模块还是自己发」（{@code 00-scope} §八 第 1 条）。
 *
 * <h2>⚠️ 为什么只有 2 个事件</h2>
 * <p><strong>一次操作 → 一次事件。</strong>一次投递可能重试 3 次 ——
 * 若每次尝试都发事件，订阅方会把<strong>一次失败</strong>理解成 3 次独立事件，
 * 从而发 3 条告警；而且「一次通知走完」在它那里变成 N 个独立事件，
 * 它要自己聚合 —— <strong>而聚合逻辑又是一份状态机</strong>（{@code 06} §2.1）。
 *
 * <blockquote>
 * ⚠️ <strong>判据：事件是给「外部需要知道的<u>结果</u>」用的；过程细节属于日志表。</strong>
 * </blockquote>
 *
 * <h2>⚠️ 本包<u>建包时</u>就带了这个声明（预防，不是事后补）</h2>
 * <p>⚠️ <strong>M19 踩过这个坑</strong>（{@code MEMORY.md} 2.21 / 2.24）：它的
 * {@code domain/event} 包<strong>没有</strong> {@code @NamedInterface("events")}，
 * 而因为<strong>没有任何订阅方</strong>所以构建一直全绿 ——
 * 直到 M07 第一次订阅才炸出 {@code Module 'x' depends on non-exposed type}。
 *
 * <p>本模块的调用方<strong>当前也为零</strong>，因此同样<strong>没有任何测试能发现它缺失</strong>。
 * 对策：{@code ApiExportGuardTest} 有一条<strong>直接读源文件</strong>断言本行存在的守卫
 * （不指望 {@code NexoraModulithTest}），且<strong>已验证那条守卫能红</strong>。
 */
@org.springframework.modulith.NamedInterface("events")
package com.nexora.notification.domain.event;
