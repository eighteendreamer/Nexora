/**
 * M08 对外发布的领域事件（<strong>13 个</strong>）。
 *
 * <p><strong>本包必须显式导出</strong>（{@code 06-event-contract.md} §3.1 的
 * 「包可见性」）：Spring Modulith 默认 {@code Type.CLOSED}，模块内部包对外不可见，
 * 未导出的事件包会让订阅方（M19 / M13）拿不到类型，
 * 并且 {@code ApplicationModules.verify()} 直接让构建失败。
 * M01 / M02 / M04 / M05 / M07 都踩过「先编码、后补 {@code @NamedInterface}」这个坑，
 * 本模块在首次编码时就声明好。
 *
 * <p><strong>13 个事件，当前 0 个订阅方</strong>（{@code 06-event-contract.md} §3.3）。
 * 这一点必须诚实标注，否则会误导读者以为「发了事件就有人处理」。
 * 事件在此<strong>先于订阅方</strong>存在，是因为 §3.1 已把「每个流转一个事件」
 * 定为契约：若等到有订阅方时再补，新事件无法覆盖已经发生的历史流转。
 *
 * <table border="1">
 *   <caption>13 个事件与触发时机（{@code 06-event-contract.md} §3.1）</caption>
 *   <tr><th>#</th><th>事件</th><th>触发点</th></tr>
 *   <tr><td>1</td><td>{@link com.nexora.task.domain.event.TaskCreatedEvent}</td>
 *       <td>创建后</td></tr>
 *   <tr><td>2</td><td>{@link com.nexora.task.domain.event.TaskUpdatedEvent}</td>
 *       <td><strong>{@code ChangeSet} 非空时</strong></td></tr>
 *   <tr><td>3</td><td>{@link com.nexora.task.domain.event.TaskAssignedEvent}</td>
 *       <td>负责人变更</td></tr>
 *   <tr><td>4</td><td>{@link com.nexora.task.domain.event.TaskStatusChangedEvent}</td>
 *       <td><strong>每次</strong>流转</td></tr>
 *   <tr><td>5</td><td>{@link com.nexora.task.domain.event.TaskCompletedEvent}</td>
 *       <td>{@code → DONE}</td></tr>
 *   <tr><td>6</td><td>{@link com.nexora.task.domain.event.TaskCancelledEvent}</td>
 *       <td>{@code → CANCELLED}</td></tr>
 *   <tr><td>7</td><td>{@link com.nexora.task.domain.event.TaskReopenedEvent}</td>
 *       <td>{@code DONE → REOPENED}</td></tr>
 *   <tr><td>8</td><td>{@link com.nexora.task.domain.event.TaskVerifiedEvent}</td>
 *       <td>{@code DONE → VERIFIED}</td></tr>
 *   <tr><td>9</td><td>{@link com.nexora.task.domain.event.TaskMovedEvent}</td>
 *       <td>移动层级</td></tr>
 *   <tr><td>10</td><td>{@link com.nexora.task.domain.event.TaskRequirementLinkedEvent}</td>
 *       <td>需求关联变更</td></tr>
 *   <tr><td>11</td><td>{@link com.nexora.task.domain.event.TaskLabelChangedEvent}</td>
 *       <td>标签变更</td></tr>
 *   <tr><td>12</td><td>{@link com.nexora.task.domain.event.TaskCommentAddedEvent}</td>
 *       <td>添加评论</td></tr>
 *   <tr><td>13</td><td>{@link com.nexora.task.domain.event.TaskWorkLogRecordedEvent}</td>
 *       <td>登记工时</td></tr>
 * </table>
 *
 * <p><strong>为什么 4–8 号既发通用事件又发专用事件</strong>
 * （{@code 06-event-contract.md} §3.2.2）：订阅方要的粒度不同——
 * M19 要「状态变了」（{@code TaskStatusChangedEvent}），
 * M13 要「完成了」（{@code TaskCompletedEvent}）。代价是一次流转可能产生两个事件，
 * {@code 09-test-plan.md} §3.9 会断言「一次流转产生的事件数量与种类」，
 * 让「多发了一个」这件事在测试里可见。
 *
 * <p><strong>没有 {@code TaskDeletedEvent}</strong>：本模块不提供物理删除
 * （{@code 04-api-contract.md}）——没有「删除」这个动作，就没有对应的事件。
 *
 * <p><strong>载荷的四条禁令</strong>（{@code 06-event-contract.md} §3.4）：
 *
 * <table border="1">
 *   <caption>不放什么，以及为什么</caption>
 *   <tr><th>#</th><th>禁令</th><th>原因</th></tr>
 *   <tr><td>1</td><td>不携带长文本（描述 / 评论正文 / 取消理由 / 重新打开理由）</td>
 *       <td>事件会被序列化进日志与可能的消息表；长文本让事件变重，
 *           且理由里可能含个人评价</td></tr>
 *   <tr><td>2</td><td>不携带敏感值（{@code storageKey}、自定义字段值、任何凭据）</td>
 *       <td>实施文档 §57；{@code storageKey} 是内部标识，泄露后配合其它漏洞可能被利用</td></tr>
 *   <tr><td>3</td><td>字段用 {@code String} 不用枚举（状态 / 类型 / 角色）</td>
 *       <td>「M19 因为 M08 加了一个 {@code task_type} 取值而编译失败」是不必要的耦合
 *           （与 M06 的 {@code projectRoleOf} 返回 {@code String} 同一决策）</td></tr>
 *   <tr><td>4</td><td>只含值类型（{@code String} / 基本类型 / {@code Instant} /
 *       {@code List<Long>} / {@code BigDecimal}）</td>
 *       <td>不含实体——引用实体会让订阅方拿到一个已脱离会话的对象</td></tr>
 * </table>
 *
 * <p><strong>跨模块的标量一律用 {@code String}</strong>，标识类字段用
 * {@code long} / {@code Long}，与 M06 的 {@code ProjectCreatedEvent} 保持一致。
 *
 * <p><strong>事件由命令服务构造，不由聚合产生</strong>（{@code 06-event-contract.md} §3.5）：
 * 聚合不知道操作人、不知道 {@code affectedDescendants}（那是一次批量更新的结果）。
 * 聚合产生 {@code ChangeSet}（字段级 diff），命令服务产生事件（发生了什么 + 谁做的）。
 * 发布走 Core 的 {@code CommandSupport.publish}，<strong>且必须在持久化之后</strong>——
 * 反过来的后果是订阅方处理了一个不存在的任务。
 *
 * <p><strong>审计不走事件</strong>（{@code 06-event-contract.md} §2）：
 * 审计走 Core 的 {@code AuditEventPublisher} 端口（同步、持久化之后、同一调用栈内），
 * 因为「订阅方挂了 → 审计丢了」对合规不可接受。
 */
@org.springframework.modulith.NamedInterface("events")
package com.nexora.task.domain.event;
