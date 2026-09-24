/**
 * Nexora_Task 对外契约。
 *
 * <p>其它模块（M09 测试用例 / M13 报表 / M19 存储）<strong>只能</strong>依赖本包与
 * {@code com.nexora.task.domain.event}，不得引用 {@code domain} / {@code application} /
 * {@code adapter} / {@code infrastructure} 下的任何类型。与 M04 的
 * {@code com.nexora.system.api}、M05 的 {@code com.nexora.audit.api}、M06 的
 * {@code com.nexora.project.api}、M07 的 {@code com.nexora.requirement.api} 同一约定。
 *
 * <p><strong>为什么现在就要把包声明出来</strong>：Spring Modulith 的
 * {@code ApplicationModules.verify()} 会因为「未导出的包被外部引用」直接让构建失败。
 * M01 / M02 / M04 / M05 / M06 / M07 都踩过「交付时才发现没导出」这个坑——
 * 边界声明与模块骨架同批交付，代价最低。
 *
 * <p><strong>本门面不做可见性过滤与权限判定</strong>：与 M06 的
 * {@code ProjectQueryFacade} 同一原则。M09 / M13 的调用是内部调用，不是用户请求；
 * 可见性是入口（HTTP 层）的职责，不是 Facade 的职责。
 *
 * <h2>两个刻意不放进本包的类型</h2>
 *
 * <table border="1">
 *   <caption>为什么不暴露状态 / 类型的枚举</caption>
 *   <tr><th>候选</th><th>本稿的选择与理由</th></tr>
 *   <tr>
 *     <td>{@code TaskStatus} / {@code TaskType}</td>
 *     <td><strong>不放进本包</strong>。暴露 Java 枚举会鼓励调用方写 {@code switch}，
 *         从而把「M08 加一个状态值」变成「M09 编译失败」——
 *         不必要的耦合（M06 的决策 D61 / M07 同一取舍）。
 *         <strong>与 M06 / M07 一致</strong>：Facade 的 {@code status} 与
 *         {@code taskType} 都是 {@code String}。<br>
 *         <strong>调用方需要「已知取值清单」时</strong>：读
 *         {@link com.nexora.task.api.TaskSnapshot} 的 Javadoc
 *         （那里逐字列出了 7 个状态与 5 个类型），或读 REST 契约
 *         {@code 04-api-contract.md} §3.3。<strong>必须处理未知值</strong>——
 *         写 {@code switch} 时要写 {@code default}，并选一个安全方向
 *         （安全方向是「当作不可写」，见 {@code isTaskWritable}）。
 *     </td>
 *   </tr>
 *   <tr>
 *     <td>{@code TaskVisibility}</td>
 *     <td><strong>不放进本包</strong>：本模块的可见性<strong>完全复用 M06</strong>——
 *         {@code ProjectVisibilityFacade} + {@code VisibleProjects}。
 *         在这里再造一个可见性类型会让「过滤规则有两份实现」，
 *         而两份实现漂移的后果是<strong>静默越权</strong>。
 *     </td>
 *   </tr>
 * </table>
 *
 * <p><strong>本模块不提供「写」门面</strong>（与 M07 同源）：跨模块写任务会让
 * 「谁有权改」这件事散到别的模块里。M09 / M13 / M19 若需要联动，
 * 走<strong>订阅事件</strong>（{@code com.nexora.task.domain.event}）
 * 而不是反向调用写接口。这与 M06 / M07 的取舍一致（都只有查询门面）。
 */
@org.springframework.modulith.NamedInterface("api")
package com.nexora.task.api;
