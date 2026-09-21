/**
 * Nexora_Requirement 对外契约。
 *
 * <p>其它模块（M08 / M09 / M19）<strong>只能</strong>依赖本包与
 * {@code com.nexora.requirement.domain.event}，不得引用 {@code domain} /
 * {@code application} / {@code adapter} / {@code infrastructure} 下的任何类型。
 * 与 M04 的 {@code com.nexora.system.api}、M05 的 {@code com.nexora.audit.api}、
 * M06 的 {@code com.nexora.project.api} 同一约定。
 *
 * <p><strong>为什么现在就要把包声明出来</strong>：Spring Modulith 的
 * {@code ApplicationModules.verify()} 会因为「未导出的包被外部引用」直接让构建失败。
 * M01 / M02 / M04 / M05 / M06 都踩过「交付时才发现没导出」这个坑——
 * 边界声明与模块骨架同批交付，代价最低。
 *
 * <p><strong>本门面不做可见性过滤与权限判定</strong>：与 M06 的
 * {@code ProjectQueryFacade} 同一原则。M08 的「这个任务属于哪条需求」是内部调用，
 * 不是用户请求；可见性是入口（HTTP 层）的职责，不是 Facade 的职责。
 *
 * <h2>两个刻意不放进本包的类型</h2>
 *
 * <table border="1">
 *   <caption>为什么不暴露状态 / 类型的枚举</caption>
 *   <tr><th>候选</th><th>本稿的选择与理由</th></tr>
 *   <tr>
 *     <td>{@code RequirementStatus} / {@code RequirementType}
 *         （{@code 04-api-contract.md} §13 的表格里写作「暴露」）</td>
 *     <td><strong>不放进本包</strong>。两个理由：<br>
 *         ① {@code §13} 的同一张表紧接着写明「<strong>但不作为 Facade 的返回类型</strong>……
 *            枚举只是『已知取值的清单』，<strong>不是契约的一部分</strong>」——
 *            既然不是契约，就不该由 {@code @NamedInterface} 导出；<br>
 *         ② 本模块的 8 态是<strong>演进中的概念</strong>（将来可能加 {@code ON_HOLD} /
 *            {@code BLOCKED}），暴露 Java 枚举会鼓励调用方写 {@code switch}，
 *            从而把「M07 加一个状态」变成「M08 编译失败」（M06 的决策 D61 同一取舍）。<br>
 *         <strong>与 M06 一致</strong>：M06 的 {@code ProjectRole} 也是封闭枚举，
 *         但它位于 {@code com.nexora.project.domain.model}（未导出），
 *         Facade 的 {@code projectRoleOf} 返回 {@code String}。<br>
 *         <strong>调用方需要「已知取值清单」时</strong>：读
 *         {@link com.nexora.requirement.api.RequirementSnapshot} 的 Javadoc
 *         （那里逐字列出了 8 个状态与 3 个类型），或读 REST 契约
 *         {@code 04-api-contract.md} §3.3。<strong>必须处理未知值</strong>——
 *         写 {@code switch} 时要写 {@code default}，并选一个安全方向。
 *     </td>
 *   </tr>
 *   <tr>
 *     <td>{@code RequirementVisibility}</td>
 *     <td><strong>不放进本包</strong>：本模块的可见性<strong>完全复用 M06</strong>
 *         （决策 D2）——{@code ProjectVisibilityFacade} + {@code VisibleProjects}。
 *         在这里再造一个可见性类型会让「过滤规则有两份实现」，
 *         而两份实现漂移的后果是<strong>静默越权</strong>。
 *     </td>
 *   </tr>
 * </table>
 *
 * <p><strong>本模块不提供「写」门面</strong>：跨模块写需求会让「谁有权改」这件事
 * 散到别的模块里。M08 / M09 若需要联动，走<strong>订阅事件</strong>
 * （{@code com.nexora.requirement.domain.event}）而不是反向调用写接口。
 * 这与 M06 的取舍一致（M06 也只有查询门面）。
 */
@org.springframework.modulith.NamedInterface("api")
package com.nexora.requirement.api;
