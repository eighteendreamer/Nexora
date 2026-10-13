/**
 * Nexora_Server 的对外契约（<strong>其它模块只能 import 这个包</strong>）。
 *
 * <p>依据 AGENTS.md 的模块边界规则：
 * 「模块只通过 {@code Public API / Facade}、{@code Domain Event}、
 * {@code Infrastructure Adapter} 通信」。
 *
 * <h2>本包的内容</h2>
 * <table border="1">
 *   <caption>对外契约</caption>
 *   <tr><th>类型</th><th>用途</th></tr>
 *   <tr><td>{@link com.nexora.server.api.ServerQueryFacade}</td>
 *       <td>读服务器的元数据（**不含凭据**）</td></tr>
 *   <tr><td>{@link com.nexora.server.api.ServerSnapshot}</td>
 *       <td>服务器快照（**不含凭据**）</td></tr>
 *   <tr><td>{@link com.nexora.server.api.ServerExecutionFacade}</td>
 *       <td>执行一条命令（M11/M13 的既有通道；M14 的构建步骤）</td></tr>
 *   <tr><td>{@link com.nexora.server.api.CommandGateFacade}</td>
 *       <td>危险命令**判定**（M14 的承重墙——委托平台唯一的 {@code nexoraCommandPolicy}
 *       实例；「按钮即确认」的假设对 M14 不成立，CONFIRM 的语义由消费方映射为拒）</td></tr>
 * </table>
 *
 * <h2>⚠️ 本包<u>刻意不提供</u>的东西</h2>
 * <ul>
 *   <li><strong>任何凭据相关的方法</strong> ——
 *       见 {@code ServerSnapshot} 的说明：
 *       跨模块给「能做某件事的能力」，而不是给「做那件事的原料」；</li>
 *   <li><strong>{@code ServerCommandFacade}</strong> ——
 *       {@code 01-module-design.md} §3.2 已<strong>预留它的位置</strong>，
 *       但<strong>第一版不实现</strong>（M11 / M15 未交付）。
 *       预留的理由：让 M11 交付时能一次定好 facade 形状，
 *       避免 M15 交付时再改 M10 的 api 包（**改 api 包 = 改别人的模块**）；</li>
 *   <li><strong>领域模型</strong>（{@code Server} 等） ——
 *       它们是 M10 的内部实现，改它们不应影响消费方。</li>
 * </ul>
 *
 * <h2>⚠️ 当前调用方为零</h2>
 * <p>M11 / M12 / M13 / M15 都未交付 ——
 * 因此本包的形状由<strong>契约测试</strong>守住，而不是由真实调用方守住。
 */

/**
 * ⚠️⚠️ 本注解是**必须的** —— 少了它，其它模块**无法**引用本包的任何一个类型。
 *
 * <h2>它为什么曾经缺失（M11 交付时才暴露）</h2>
 * <p>Spring Modulith 的 {@code ApplicationModules.verify()} 要求
 * <strong>被外部引用的包必须显式声明为命名接口</strong>。
 * <p>M10 交付时本包**没有**这个注解，而<strong>当时没有任何模块依赖它</strong>
 * （{@code ServerQueryFacade} 的调用方是 M11 / M12 / M13 / M15，全都未交付）——
 * 因此**构建全绿**。
 * <p>⚠️ M11 交付时第一次 import 它，{@code NexoraModulithTest} 立刻报：
 * <pre>
 * Module 'resource' depends on non-exposed type
 * com.nexora.server.api.ServerQueryFacade within module 'server'!
 * </pre>
 *
 * <p><strong>判据：一个「没有消费者的对外契约」无法被验证 ——
 * 它的导出声明只能靠「照抄同类模块」来保证。</strong>
 * M06 / M07 / M08 / M09 的 {@code api/package-info.java} 都有这一行
 * （M06 的注释里甚至写了「M01/M02/M04/M05 都踩过交付时才发现没导出」）——
 * <strong>而 M10 漏了</strong>。
 */
@org.springframework.modulith.NamedInterface("api")

package com.nexora.server.api;
