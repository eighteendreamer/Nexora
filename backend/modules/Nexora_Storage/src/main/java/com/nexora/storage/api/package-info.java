/**
 * Nexora_Storage 的对外契约（<strong>其它模块只能 import 这个包</strong>）。
 *
 * <p>依据 AGENTS.md 的模块边界规则：
 * 「模块只通过 {@code Public API / Facade}、{@code Domain Event}、
 * {@code Infrastructure Adapter} 通信」。
 *
 * <h2>本包的内容</h2>
 * <table border="1">
 *   <caption>对外契约</caption>
 *   <tr><th>类型</th><th>用途</th></tr>
 *   <tr><td>{@link com.nexora.storage.api.StorageFacade}</td>
 *       <td>M07 / M08 / M09 用来<strong>核实「这个键是我们签发的」</strong></td></tr>
 *   <tr><td>{@link com.nexora.storage.api.StorageObjectSnapshot}</td>
 *       <td>对象的只读快照</td></tr>
 * </table>
 *
 * <h2>⚠️ 本包<u>刻意不提供</u>的东西</h2>
 * <ul>
 *   <li><strong>任何「上传 / 下载字节」的方法</strong> ——
 *       字节走<strong>预签名 URL 直传</strong>（{@code 00-scope} D5/D6），
 *       本模块的 HTTP 接口也不传输字节；</li>
 *   <li><strong>「预分配键」的方法</strong> ——
 *       它由<strong>前端直接调 HTTP 端点</strong>（{@code 04-api-contract} 端点 1），
 *       不是模块间调用。<strong>把它做成 Facade 方法会让两个入口并存</strong>；</li>
 *   <li><strong>领域模型</strong>（{@code StorageObject} / {@code ObjectKey} 等）——
 *       它们是 M19 的内部实现，改它们不应影响消费方。</li>
 * </ul>
 *
 * <h2>⚠️ 当前调用方为零</h2>
 * <p>M07 / M08 / M09 的「登记元数据」<strong>尚未改为调本门面</strong>
 * （`01-module-design` §四 已登记那批改动）。
 * 因此本包的形状由<strong>契约测试</strong>守住，而不是由真实调用方守住。
 */

/**
 * ⚠️⚠️ 本注解是**必须的** —— 少了它，其它模块**无法**引用本包的任何一个类型。
 *
 * <h2>它为什么曾经缺失（M10 交付时）</h2>
 * <p>Spring Modulith 的 {@code ApplicationModules.verify()} 要求
 * <strong>被外部引用的包必须显式声明为命名接口</strong>。
 * <p>M10 交付时它的 {@code api} 包<strong>没有</strong>这个注解，
 * 而<strong>当时没有任何模块依赖它</strong> —— 因此<strong>构建全绿</strong>。
 * M11 交付时第一次 import 它，{@code NexoraModulithTest} 立刻报：
 * <pre>
 * Module 'resource' depends on non-exposed type
 * com.nexora.server.api.ServerQueryFacade within module 'server'!
 * </pre>
 *
 * <p><strong>判据：一个「没有消费者的对外契约」无法被验证 ——
 * 它的导出声明只能靠「照抄同类模块」来保证。</strong>
 * <p>⚠️ 本模块的调用方（M07/M08/M09）<strong>现在也还没接上</strong> ——
 * 因此这一行<strong>同样是「照抄」来的</strong>，而不是被编译错误逼出来的。
 * 本注释存在的意义就是让下一个人知道：**它现在没有被验证过。**
 */
@org.springframework.modulith.NamedInterface("api")

package com.nexora.storage.api;
