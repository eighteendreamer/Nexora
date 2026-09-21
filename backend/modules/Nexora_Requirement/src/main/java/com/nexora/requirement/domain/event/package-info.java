/**
 * M07 对外发布的领域事件。
 *
 * <p><strong>本包必须显式导出</strong>（{@code 06-event-contract.md} §1.2）：
 * Spring Modulith 默认 {@code Type.CLOSED}，模块内部包对外不可见，
 * 未导出的事件包会让订阅方（M08 / M09 / M19）拿不到类型，
 * 并且 {@code ApplicationModules.verify()} 直接让构建失败。
 * M01 / M02 / M04 / M05 都踩过「先编码、后补 {@code @NamedInterface}」这个坑，
 * 本模块在首次编码时就声明好。
 *
 * <p><strong>12 个事件，当前 0 个订阅方</strong>（{@code 02-domain-model.md} §11.3、
 * {@code 06-event-contract.md} §3.3）。这一点必须诚实标注，否则会误导读者以为
 * 「发了事件就有人处理」。事件在此<strong>先于订阅方</strong>存在，是因为
 * {@code 06-event-contract.md} §3.1 已把「每个流转一个事件」定为契约：
 * 若等到有订阅方时再补，新事件无法覆盖已经发生的历史流转。
 *
 * <table border="1">
 *   <caption>12 个事件与触发时机（{@code 06-event-contract.md} §3.1）</caption>
 *   <tr><th>#</th><th>事件</th><th>触发时机</th></tr>
 *   <tr><td>1</td><td>{@link RequirementCreatedEvent}</td><td>创建后（含从模板创建）</td></tr>
 *   <tr><td>2</td><td>{@link RequirementUpdatedEvent}</td><td>基本信息更新后</td></tr>
 *   <tr><td>3</td><td>{@link RequirementSubmittedEvent}</td>
 *       <td>{@code DRAFT → SUBMITTED} 与 {@code REJECTED → SUBMITTED}</td></tr>
 *   <tr><td>4</td><td>{@link RequirementApprovedEvent}</td>
 *       <td>{@code SUBMITTED / REVIEWING → APPROVED}</td></tr>
 *   <tr><td>5</td><td>{@link RequirementRejectedEvent}</td>
 *       <td>{@code SUBMITTED / REVIEWING → REJECTED}</td></tr>
 *   <tr><td>6</td><td>{@link RequirementStartedEvent}</td>
 *       <td>{@code APPROVED → IN_PROGRESS}</td></tr>
 *   <tr><td>7</td><td>{@link RequirementCompletedEvent}</td>
 *       <td>{@code IN_PROGRESS → DONE}</td></tr>
 *   <tr><td>8</td><td>{@link RequirementCancelledEvent}</td>
 *       <td>六态 → {@code CANCELLED}（含级联）</td></tr>
 *   <tr><td>9</td><td>{@link RequirementMovedEvent}</td><td>层级变更后</td></tr>
 *   <tr><td>10</td><td>{@link RequirementOwnerChangedEvent}</td><td>负责人变更后</td></tr>
 *   <tr><td>11</td><td>{@link RequirementCommentAddedEvent}</td><td>评论添加后</td></tr>
 *   <tr><td>12</td><td>{@link RequirementAttachmentAddedEvent}</td>
 *       <td>附件元数据登记后（此时状态仍是 {@code PENDING}）</td></tr>
 * </table>
 *
 * <p><strong>没有 {@code RequirementDeletedEvent}</strong>：本模块不提供物理删除
 * （{@code 04-api-contract.md} §3.6）——没有「删除」这个动作，就没有对应的事件。
 *
 * <p><strong>已知缺口（必须记录，不是遗漏）</strong>：{@code reopen}
 * （{@code DONE → IN_PROGRESS}，流转表第 10 行）<strong>没有对应事件</strong>，
 * 而 {@code 06-event-contract.md} §3.1 的清单只有 12 个。
 * 后果是订阅方无法通过事件感知「已完成的需求被重开」。
 * 不现在补的理由：本模块订阅方为 0，而事件一旦发布就不能改语义；
 * 新增事件是向后兼容的，应当等到真有订阅方提出需求时再加。
 *
 * <p><strong>为什么是 6 个流转事件而不是 1 个通用的
 * {@code RequirementStatusChangedEvent}</strong>（{@code 06-event-contract.md} §3.1）：
 * M07 的 8 态是<strong>有分支的图</strong>，订阅方的兴趣点不同
 * （M08 只关心 {@code RequirementApprovedEvent}）。
 * 用一个通用事件会让每个订阅方各写一遍 {@code switch (to)}，
 * 且<strong>新增状态时订阅方不会收到编译错误</strong>。
 *
 * <p><strong>载荷纪律（四条禁令，{@code 06-event-contract.md} §3.4）</strong>：
 *
 * <table border="1">
 *   <caption>不放什么，以及为什么</caption>
 *   <tr><th>#</th><th>禁令</th><th>原因</th></tr>
 *   <tr><td>1</td><td>不放需求正文（{@code description}）</td>
 *       <td>事件将来可能被投递到 MQ 与日志；正文最长 20000 字符，会让事件极重</td></tr>
 *   <tr><td>2</td><td>不放自定义字段的值</td>
 *       <td>自定义字段由租户自由定义，{@code text} 类型可以放任何东西</td></tr>
 *   <tr><td>3</td><td>不放驳回理由 / 取消理由全文</td>
 *       <td>可能含对个人的评价。只放「有理由」这个事实；
 *           需要全文的订阅方<strong>回查详情接口</strong>——
 *           而回查会走可见性校验，比事件直接带理由更安全</td></tr>
 *   <tr><td>4</td><td>不放附件内容与 {@code storage_key}</td>
 *       <td>{@code storage_key} 是内部标识，泄露后配合其它漏洞可能被利用</td></tr>
 * </table>
 *
 * <p><strong>跨模块的标量一律用 {@code String}</strong>（状态 / 类型 / 优先级 / 角色 / 操作人）：
 * 事件里出现 {@code domain.model} 的枚举会让「M07 加一个枚举值」变成
 * 「M08 编译失败」——那是不必要的耦合（与 M06 的 D61 同一取舍）。
 * 反过来，标识类字段用 {@code long} / {@code Long}，与 M06 的
 * {@code ProjectCreatedEvent} 保持一致。
 *
 * <p><strong>事件由命令服务构造，不由聚合产生</strong>（{@code 06-event-contract.md} §3.5）：
 * 聚合不知道操作人（来自 Core 的 {@code CurrentOperatorResolver}）、
 * 不知道 {@code asGovernor}（来自 M06 的可见性判定）、
 * 也不知道 {@code affectedDescendants}（那是一次批量更新的结果）。
 * 聚合产生 {@code ChangeSet}（字段级 diff），命令服务产生事件（发生了什么 + 谁做的），
 * 两者分工不同。发布走 Core 的 {@code CommandSupport.publish}，不自己调
 * {@code ApplicationEventPublisher}。
 */
@org.springframework.modulith.NamedInterface("events")
package com.nexora.requirement.domain.event;
