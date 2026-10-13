/**
 * Nexora_CICD 的对外契约（<strong>其它模块只能 import 这个包</strong>）。
 *
 * <p>依据 AGENTS.md 的模块边界规则：「模块只通过 {@code Public API / Facade}、
 * {@code Domain Event}、{@code Infrastructure Adapter} 通信」。
 *
 * <h2>本包的内容（恰好两个类型——声明守卫钉住）</h2>
 * <table border="1">
 *   <caption>对外契约</caption>
 *   <tr><th>类型</th><th>用途</th></tr>
 *   <tr><td>{@link com.nexora.cicd.api.CiRunFacade}</td>
 *       <td>触发一次 pipeline + 查运行结果（M15/M16 的将来接口——v1 零调用方）</td></tr>
 *   <tr><td>{@link com.nexora.cicd.api.RunResultSnapshot}</td>
 *       <td>运行结果快照（**自包含**：只引 JDK 类型；status 是字符串）</td></tr>
 * </table>
 *
 * <h2>⚠️ v1 零调用方 → 声明守卫是唯一的边界测试</h2>
 * <p>「没有消费者的对外契约」无法被边界测试验证——因此 {@code 09} 的守卫直接断言
 * <strong>本包的声明面恰好是上面两个类型</strong>，并验证守卫会红
 * （{@code MEMORY.md} 2.18）。
 *
 * <h2>⚠️ 本模块发布 0 个领域事件（{@code 06}）</h2>
 * <p>六个候选逐条核对过——没有任何已交付 / 将交付的订阅方。因此本包也**没有
 * {@code events} 子包**（断言「不存在」，不是「留空包」）。
 */
@org.springframework.modulith.NamedInterface("api")
package com.nexora.cicd.api;
