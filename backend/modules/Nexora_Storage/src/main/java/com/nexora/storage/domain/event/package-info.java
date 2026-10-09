/**
 * Nexora_Storage 领域事件，同时作为<strong>跨模块的集成事件契约</strong>对外暴露。
 *
 * <p>实施文档 §4.2 允许模块间通过 Domain Event 通信，因此本包声明为
 * {@link org.springframework.modulith.NamedInterface}。订阅方（M07 / M08 / M09）
 * 只能依赖本包中的事件类型，不得引用 {@code domain.model} / {@code domain.port}
 * / {@code domain.service} —— 后者要经 {@code api} 包的
 * {@link com.nexora.storage.api.StorageFacade}。
 *
 * <h2>事件清单（<strong>恰好 3 个</strong>）</h2>
 * <table border="1">
 *   <caption>发布的事件</caption>
 *   <tr><th>#</th><th>事件</th><th>触发</th><th>预期订阅方</th></tr>
 *   <tr><td>1</td><td>{@link com.nexora.storage.domain.event.StorageObjectVerifiedEvent}</td>
 *       <td>{@code PENDING → READY}（服务端 {@code stat()} 核实通过）</td>
 *       <td><strong>M07 / M08 / M09</strong>（据此把自己的附件置为 {@code READY}）</td></tr>
 *   <tr><td>2</td><td>{@link com.nexora.storage.domain.event.StorageObjectFailedEvent}</td>
 *       <td>{@code PENDING → FAILED}（{@code stat} 为空或大小严重不符）</td>
 *       <td><strong>M07 / M08 / M09</strong></td></tr>
 *   <tr><td>3</td><td>{@link com.nexora.storage.domain.event.StorageObjectDeletedEvent}</td>
 *       <td>软删除</td>
 *       <td>无（供 M05 审计检索）</td></tr>
 * </table>
 *
 * <p>⚠️ <strong>「预期订阅方」是建议而不是契约</strong>（{@code 06-event-contract.md} §一）——
 * 订阅方必须自己核实要不要订阅。
 *
 * <p>⚠️ <strong>本包曾经没有这个声明</strong>：M19 交付时 3 个事件都建好了，
 * 但<strong>没有任何模块 import 它们</strong>，因此 {@code NexoraModulithTest}
 * 从不报 {@code depends on non-exposed type} —— 构建全绿。
 * 直到 M07 第一次订阅才暴露。<strong>这正是「没有消费者的对外契约无法被边界测试验证」。</strong>
 */
@org.springframework.modulith.NamedInterface("events")
package com.nexora.storage.domain.event;
