/**
 * Nexora_TestCase 的<strong>对外契约</strong>（其它模块唯一可见的包）。
 *
 * <p><strong>本包必须显式导出</strong>：Spring Modulith 默认 {@code Type.CLOSED}，
 * 未导出会让调用方拿不到类型，且 {@code ApplicationModules.verify()} 直接让构建失败。
 *
 * <table border="1">
 *   <caption>本包的内容与调用方</caption>
 *   <tr><th>类型</th><th>用途</th><th>当前调用方</th></tr>
 *   <tr><td>{@link TestCaseQueryFacade}</td>
 *       <td>用例查询（覆盖率报表 / 通知）</td>
 *       <td>⬜ <strong>无</strong>（M13 / M19 未交付）</td></tr>
 *   <tr><td>{@link TestCaseSnapshot}</td>
 *       <td>用例只读快照</td>
 *       <td>同上</td></tr>
 *   <tr><td>{@link TestProvider}</td>
 *       <td>外部测试平台接入契约</td>
 *       <td>⬜ <strong>无，且本阶段无实现</strong>（{@code 01-module-design.md} §4.8）</td></tr>
 *   <tr><td>{@link TestCaseApiErrorCode}</td>
 *       <td>门面专用错误码（参数防御 / 依赖不可用）</td>
 *       <td>本模块的 {@code api} 实现</td></tr>
 * </table>
 *
 * <p>⚠️ <strong>本包当前的调用方为零</strong>——这是一个必须诚实标注的事实，
 * 而不是遗漏：M13 / M19 都还没交付，而 M07 / M08 <strong>不依赖 M09</strong>
 * （数据所有权在 M09，通过 {@code test_case.requirement_id} /
 * {@code test_case.task_id} <strong>反向引用</strong>）。
 *
 * <p><strong>为什么不因此删掉这些类型</strong>：删掉会让 M13 / M19 交付时
 * <strong>没有契约可依</strong>，只能回头改 M09（一次跨模块的文件改动）。
 * 处置按 {@code ROADMAP.md} §5.2.1 第 3 条：
 * <strong>每个方法要么有调用方、要么有守卫测试断言它存在且契约完整</strong>。
 *
 * <p><strong>本模块<u>不</u>提供的方法</strong>（{@code 04-api-contract.md} §10.1 的缺口说明）：
 * 没有 {@code isTestCaseWritable} 这类「可写性判定」方法——
 * 因为<strong>没有任何模块需要往用例上写关联</strong>
 * （M09 是链条的末端：它引用需求与任务，而<strong>不被它们引用</strong>）。
 * 将来若真有需要（如 M13 要「标记用例已被覆盖」），<strong>那时按 M07 / M08 的形状新增</strong>，
 * 而不是现在造一个用不上的。
 *
 * <p><strong>与 {@code domain.event} 包的分工</strong>：
 * 本包是<strong>同步的查询契约</strong>（调用方主动来拿数据），
 * {@code domain.event} 是<strong>异步的通知契约</strong>（本模块推出去）。
 * 两者都导出，但<strong>语义完全不同</strong>——
 * 需要「当前值」的用本包，需要「发生了什么」的订阅事件。
 */
@org.springframework.modulith.NamedInterface("api")
package com.nexora.testcase.api;
