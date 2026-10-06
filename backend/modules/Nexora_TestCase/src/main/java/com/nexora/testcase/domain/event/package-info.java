/**
 * Nexora_TestCase 的<strong>对外发布</strong>领域事件。
 *
 * <p><strong>本包必须显式导出</strong>（{@code 06-event-contract.md} §1.2）：
 * Spring Modulith 默认 {@code Type.CLOSED}，模块内部包对外不可见，
 * 未导出的事件包会让订阅方拿不到类型，
 * 并且 {@code ApplicationModules.verify()} 直接让构建失败。
 * M01 / M02 / M04 / M05 / M06 / M07 / M08 都踩过「先编码、后补
 * {@code @NamedInterface}」这个坑，本模块在首次编码时就声明好。
 *
 * <p><strong>10 个事件，当前 0 个订阅方</strong>
 * （{@code 06-event-contract.md} §3.3、{@code 00-scope.md} §六）。
 * 这一点必须诚实标注，否则会误导读者以为「发了事件就有人处理」。
 * 事件在此<strong>先于订阅方</strong>存在，是因为契约已把事件集定死：
 * 若等到有订阅方时再补，新事件无法覆盖已经发生的历史。
 *
 * <table border="1">
 *   <caption>10 个事件与触发时机（{@code 06-event-contract.md} §3.1 的<strong>逐字</strong>清单）</caption>
 *   <tr><th>#</th><th>事件</th><th>触发时机</th></tr>
 *   <tr><td>1</td><td>{@link TestProjectCreatedEvent}</td><td>创建测试项目后</td></tr>
 *   <tr><td>2</td><td>{@link TestSuiteCreatedEvent}</td><td>创建套件后</td></tr>
 *   <tr><td>3</td><td>{@link TestSuiteMovedEvent}</td><td>移动套件（<strong>含整棵子树</strong>）后</td></tr>
 *   <tr><td>4</td><td>{@link TestCaseCreatedEvent}</td><td>创建用例后</td></tr>
 *   <tr><td>5</td><td>{@link TestCaseUpdatedEvent}</td><td>基本信息更新后（<strong>内容无变化不发</strong>）</td></tr>
 *   <tr><td>6</td><td>{@link TestCaseStepsReplacedEvent}</td><td>步骤整组替换后（<strong>内容无变化不发</strong>）</td></tr>
 *   <tr><td>7</td><td>{@link TestCaseStatusChangedEvent}</td><td>状态流转成功后（<strong>每次</strong>都发）</td></tr>
 *   <tr><td>8</td><td>{@link TestCaseVersionCreatedEvent}</td><td>关键变更生成新版本后（<strong>不是每次写都发</strong>）</td></tr>
 *   <tr><td>9</td><td>{@link TestCaseLinkedEvent}</td><td>关联 / 解除关联需求或任务后（{@code linkType} 区分）</td></tr>
 *   <tr><td>10</td><td>{@link TestCaseAttachmentAddedEvent}</td>
 *       <td>附件元数据登记后（此时状态仍是 {@code PENDING}）</td></tr>
 * </table>
 *
 * <p>⚠️ <strong>本清单曾与实现不一致，已于 2026-09-30 更正</strong>：
 * 原表列的 {@code TestCaseRequirementLinkedEvent} / {@code TestCaseTaskLinkedEvent} /
 * {@code TestCaseTagChangedEvent} / {@code TestCaseSuiteChangedEvent} <strong>四个类并不存在</strong>
 * （前两者被合并为 {@link TestCaseLinkedEvent}，后两者在契约里没有对应事件），
 * 同时<strong>漏掉了</strong> {@link TestProjectCreatedEvent} /
 * {@link TestSuiteCreatedEvent} / {@link TestSuiteMovedEvent}。
 *
 * <p>⚠️ <strong>这个错误能存活下来的原因值得记下</strong>：
 * Javadoc 的 {@code @link} <strong>不参与编译期校验</strong>——
 * 指向不存在的类型不会让 {@code mvn compile} 失败，
 * 只会让 {@code mvn javadoc:javadoc} 报一条容易被忽略的警告。
 * 因此「事件清单」这类<strong>纯文档性质的一致性</strong>必须靠
 * <strong>守卫测试</strong>（断言 {@code domain.event} 包下的 {@code public record}
 * 恰好是契约里的这 10 个）来钉住，而不是靠「我核对过」。
 *
 * <p><strong>没有 {@code TestCaseDeletedEvent}</strong>：本模块不提供物理删除
 * （{@code 02-domain-model.md} §11）——没有「删除」这个动作，就没有对应的事件。
 *
 * <p><strong>「内容不变不发事件」有两个落点</strong>
 * （{@code 04-api-contract.md} §4.6 / {@code 06-event-contract.md} §5.1），
 * 漏一个都会<strong>用噪声淹没订阅方</strong>：
 * <ul>
 *   <li>{@link TestCaseUpdatedEvent}：{@code ChangeSet.isEmpty()} 时不发
 *       （{@code 02-domain-model.md} §7.4）</li>
 *   <li>{@link TestCaseStepsReplacedEvent}：步骤内容与旧值完全相同时不发
 *       （不是「提交了就不发」，而是「<strong>真的没变</strong>才不发」）</li>
 * </ul>
 *
 * <p>⚠️ <strong>标签变更不发独立事件</strong>：它由 {@link TestCaseUpdatedEvent}
 * 的 {@code changedFields} 承载（字段名 {@code tagIds}）。
 * 契约里没有 {@code TestCaseTagChangedEvent}——
 * 「标签是元数据」与 D4b「元数据变更不触发版本」是同一判断。
 *
 * <p><strong>载荷纪律（三条禁令，{@code 06-event-contract.md} §3.4）</strong>：
 *
 * <table border="1">
 *   <caption>不放什么，以及为什么</caption>
 *   <tr><th>#</th><th>禁令</th><th>原因</th></tr>
 *   <tr><td>1</td><td>不放用例正文（{@code description} / {@code precondition} /
 *       {@code expectedResult} / <strong>步骤内容</strong>）</td>
 *       <td>⚠️ <strong>本模块的正文风险高于 M07 / M08</strong>：用例的
 *           {@code precondition} 里<strong>经常写着测试账号与密码</strong>，
 *           而<strong>事件会被序列化进日志</strong></td></tr>
 *   <tr><td>2</td><td>不放 {@code snapshot}（jsonb）的任何内容</td>
 *       <td>它是<strong>历史内容的完整副本</strong>，含禁令 1 的全部风险，且
 *           <strong>体积可能很大</strong>（上限 1 MB）</td></tr>
 *   <tr><td>3</td><td>字段用 {@code String} 不用枚举 + <strong>只含值类型</strong></td>
 *       <td>{@code String} / 基本类型 / {@code Instant} / {@code List<String>}；
 *           <strong>不含本模块的领域类型</strong>（如 {@code TestCaseStatus}）、
 *           <strong>不含实体</strong>。否则「M09 加一个枚举值」会变成
 *           「订阅方编译失败」——那是不必要的耦合</td></tr>
 * </table>
 *
 * <p><strong>四个「看起来应该带但刻意不带」的字段</strong>（§3.4）：
 * {@code title}（事件的定位是「通知发生了什么」，不是「传输数据」）、
 * 步骤内容（禁令 1，但带 {@code stepCount}）、
 * {@code snapshot}（禁令 2）、
 * 乐观锁 {@code version}（它是本模块的并发控制细节，带 {@code versionNo} 就够）、
 * {@code requirementTitle} / {@code taskTitle}（跨模块实体的全文，只带 {@code targetId}）。
 *
 * <p>⚠️ <strong>一处明示例外</strong>：{@link TestCaseAttachmentAddedEvent}
 * <strong>带了 {@code fileName}</strong>。判据是
 * <strong>「元数据可以带，内容不可以带」</strong>——
 * {@code fileName} 是元数据（它在 {@code test_case_attachment} 表里本来就是一列），
 * 而 {@code precondition} 是内容。但 {@code storageKey} <strong>不带</strong>（敏感值）。
 *
 * <p><strong>事件由命令服务构造，不由聚合产生</strong>
 * （{@code 06-event-contract.md} §3.5）：聚合不知道操作人
 * （来自 Core 的 {@code CurrentOperatorResolver}）、不知道
 * 「关联校验调了哪个 Facade」。聚合产生 {@code ChangeSet}（字段级 diff），
 * 命令服务产生事件（发生了什么 + 谁做的），两者分工不同。
 * 发布走 Core 的 {@code CommandSupport.publish}，
 * 不自己调 {@code ApplicationEventPublisher}。
 *
 * <p>⚠️ <strong>发布必须在持久化之后</strong>（{@code 06-event-contract.md} §3.5）：
 * 事件与事务的关系由 Core 的 {@code CommandSupport} 统一处理
 * （{@code AFTER_COMMIT} 语义），命令服务不得在写库前发布。
 */
@org.springframework.modulith.NamedInterface("events")
package com.nexora.testcase.domain.event;
