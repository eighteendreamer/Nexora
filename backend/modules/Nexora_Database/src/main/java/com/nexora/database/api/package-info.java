/**
 * Nexora_Database 的对外契约（<strong>其它模块只能 import 这个包</strong>）。
 *
 * <p>依据 AGENTS.md 的模块边界规则：模块只通过 Public API / Facade、Domain Event、
 * Infrastructure Adapter 通信。
 *
 * <h2>本包的内容（⚠️ <u>恰好</u>两个类型 —— 有守卫测试钉住）</h2>
 * <table border="1">
 *   <caption>对外契约</caption>
 *   <tr><th>类型</th><th>用途</th></tr>
 *   <tr><td>{@link com.nexora.database.api.DatabaseQueryFacade}</td>
 *       <td>只读查询执行（复用 D101 整链；M18 Report 数据集取数的输入）</td></tr>
 *   <tr><td>{@link com.nexora.database.api.QueryResultSnapshot}</td>
 *       <td>结果快照（**自包含**：只引用 JDK 类型，调用方不碰本模块 domain）</td></tr>
 * </table>
 *
 * <h2>⚠️ 调用方当前为零（v1 先留最小面 —— {@code 01} D112）</h2>
 * <p>M18（报表）未交付 —— 因此<strong>没有任何真实消费者</strong>能验证本门面的形状。
 * 按 {@code MEMORY.md} 2.18 的纪律：<strong>「没有消费者的对外契约」无法被边界测试验证</strong>，
 * 只能靠 ① 「照抄同类模块」（M10/M13）的导出声明（下一行）与 ② 一条
 * 「直接检查声明本身」的守卫测试（{@code DatabaseDeclarationGuardTest}）——
 * 两者都掉了，构建也全绿。
 *
 * <h2>⚠️ 它<u>不</u>提供的东西</h2>
 * <ul>
 *   <li>不做连接/元数据/历史的读 —— 那是 Web 层与 M10 的事；</li>
 *   <li>⚠️ 不提供「已校验」开关或 raw 执行入口 —— 签名上没有参数可传，
 *       「形状上不给旁路」（D112）；</li>
 *   <li>不暴露凭据的任何形态（快照里根本不存在这类字段）。</li>
 * </ul>
 */
@org.springframework.modulith.NamedInterface("api")

package com.nexora.database.api;
