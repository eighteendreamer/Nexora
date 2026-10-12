/**
 * Nexora_Log 的对外契约（<strong>其它模块只能 import 这个包</strong>）。
 *
 * <p>依据 AGENTS.md 的模块边界规则：模块只通过 Public API / Facade、Domain Event、
 * Infrastructure Adapter 通信。
 *
 * <h2>本包的内容</h2>
 * <table border="1">
 *   <caption>对外契约</caption>
 *   <tr><th>类型</th><th>用途</th></tr>
 *   <tr><td>{@link com.nexora.log.api.LogQueryFacade}</td>
 *       <td>按「服务器 + 时间窗 + 关键字」查日志（M18 报表 / M22 AI 的输入）</td></tr>
 *   <tr><td>{@link com.nexora.log.api.LogLineSnapshot}</td>
 *       <td>一行日志（**不含任何平台内部标识之外的东西**）</td></tr>
 * </table>
 *
 * <h2>⚠️ 调用方当前为零（v1 先留最小面 —— {@code 01} §3.2）</h2>
 * <p>M18（报表）/ M22（AI）都未交付 —— 因此<strong>没有任何真实消费者</strong>能验证本门面的形状。
 * 按 {@code MEMORY.md} 2.18 的纪律：<strong>「没有消费者的对外契约」无法被边界测试验证</strong>，
 * 只能靠 ① 「照抄同类模块」的导出声明（下一行）与 ② 一条「直接检查声明本身」的守卫测试
 * （{@code LogApiDeclarationTest}）——两者都掉了，构建也全绿。
 *
 * <h2>⚠️ 它<u>不</u>提供的东西</h2>
 * <ul>
 *   <li>不做检索以外的任何读（源 / 规则的清单是 <strong>Web 层</strong>的事）；</li>
 *   <li>不返回 Loki 的标签（{@code Map<String,String>}）——只给
 *       {@code sourceId}，需要名字自己经 M10 / 本模块的 Web 读；</li>
 *   <li>⚠️ 不提供「任意 LogQL 表达式」的入口 —— 那等于把查询语言透给调用方
 *       （与「前端永远传不了 LogQL」同一条红线）。</li>
 * </ul>
 */
@org.springframework.modulith.NamedInterface("api")

package com.nexora.log.api;
