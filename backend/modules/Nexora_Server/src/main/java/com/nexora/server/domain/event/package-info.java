/**
 * Nexora_Server 的领域事件（<strong>7 个</strong>）。
 *
 * <p>依据 {@code 06-event-contract.md} §3。
 *
 * <h2>事件清单（<strong>恰好 7 个</strong>）</h2>
 * <table border="1">
 *   <caption>发布的事件</caption>
 *   <tr><th>#</th><th>事件</th><th>触发</th><th>预期订阅方</th></tr>
 *   <tr><td>1</td><td>{@link com.nexora.server.domain.event.ServerRegisteredEvent}</td>
 *       <td>登记成功</td><td>M12 / M13</td></tr>
 *   <tr><td>2</td><td>{@link com.nexora.server.domain.event.ServerDeletedEvent}</td>
 *       <td>软删除</td><td>M12 / M13</td></tr>
 *   <tr><td>3</td><td>{@link com.nexora.server.domain.event.ServerOnlineStatusChangedEvent}</td>
 *       <td><strong>状态翻转</strong></td><td>M20</td></tr>
 *   <tr><td>4</td><td>{@link com.nexora.server.domain.event.ServerCredentialRotatedEvent}</td>
 *       <td>凭据轮换</td><td>无（供 M05 检索）</td></tr>
 *   <tr><td>5</td><td>{@link com.nexora.server.domain.event.ServerCommandExecutedEvent}</td>
 *       <td>命令执行完成</td><td>M13</td></tr>
 *   <tr><td>6</td><td>{@link com.nexora.server.domain.event.ServerCommandDeniedEvent}</td>
 *       <td>危险命令被拦</td><td>M20（安全告警）</td></tr>
 *   <tr><td>7</td><td>{@link com.nexora.server.domain.event.ServerHostKeyChangedEvent}</td>
 *       <td><strong>人工确认</strong>主机密钥变更</td><td>M20（安全告警）</td></tr>
 * </table>
 *
 * <p>⚠️ <strong>第 7 个是编码阶段补上的</strong>：设计稿的 {@code 06-event-contract.md} §3.1
 * 只列了 6 个，而 {@code 02-domain-model.md} §4.4 <strong>要求</strong>「确认主机密钥变更」
 * 要发 {@code ServerHostKeyChangedEvent} —— <strong>两份设计文档不一致</strong>。
 * 补上第 7 个让它们一致（它是真实的安全信号，与 {@code ServerCommandDeniedEvent} 同级）。
 *
 * <p>⚠️ <strong>7 个全部当前无订阅方</strong>（M12 / M13 / M20 都未交付）——
 * 与 M09 §3.3 同一情况。<strong>这是事实，不是遗漏。</strong>
 *
 * <h2>⚠️ 载荷的三条禁令</h2>
 * <ol>
 *   <li><strong>命令事件不含命令全文</strong>（§57：命令里可能含密码）。
 *       只带 {@code commandSha256}（可比对）+ {@code commandDigest}（可读）。</li>
 *   <li><strong>凭据事件不含任何凭据材料</strong> —— 连 {@code fingerprint} 都不含。
 *       理由：事件会被 M05 落审计，而<strong>审计的检索与导出面比凭据表更广</strong>。</li>
 *   <li><strong>枚举用 {@code String} 不用枚举类型</strong> ——
 *       订阅方不会因为本模块加了取值而<strong>编译失败</strong>，
 *       但<strong>必须处理未知值</strong>。</li>
 * </ol>
 *
 * <h2>⚠️ 发布方式与时机</h2>
 * <p>事件由<strong>应用层</strong>通过 {@code ApplicationEventPublisher} 发布，
 * <strong>不在领域层</strong>（领域层不知道 Spring）。
 * <p>发布时机<strong>必须在持久化之后</strong>：
 * <pre>
 *   Server saved = repository.update(server, expectedVersion);   // 1. 持久化
 *   CommandSupport.publish(publisher, events);                    // 2. 发事件
 *   CommandSupport.audit(auditor, "server", action, ...);         // 3. 写审计
 * </pre>
 * <p>反过来的后果：事件先发、持久化失败 → 订阅方处理了一条<strong>不存在</strong>的服务器。
 *
 * <p>⚠️ <strong>命令执行的顺序略有不同</strong>（{@code 06-event-contract.md} §3.4）：
 * 审计必须含退出码，而退出码来自 SSH 执行。因此是
 * <strong>① 执行 → ② 写命令日志 → ③ 发事件 → ④ 写审计</strong>。
 *
 * <h2>⚠️ 审计走端口，不走事件</h2>
 * <p>本模块的 <strong>20 个审计动作</strong>全部通过
 * {@code com.nexora.core.audit.AuditEventPublisher} 端口写入，
 * <strong>不是</strong> {@code ApplicationEventPublisher}（{@code 06-event-contract.md} §2）。
 * <p>三条理由：① 审计是合规要求，<strong>不能因订阅方被禁用而丢</strong>；
 * ② 字段填充规则必须全平台一致；③ 必须在持久化之后、同一调用栈内。
 * <p>⚠️ <strong>M10 独有的一条</strong>：审计不可用时<strong>拒绝执行命令</strong>
 * （写操作），而只读操作放行 —— 因为 §40 把审计列为命令执行的<strong>必要项</strong>。
 */
package com.nexora.server.domain.event;
