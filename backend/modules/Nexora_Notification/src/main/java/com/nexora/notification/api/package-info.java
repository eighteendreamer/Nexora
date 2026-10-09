/**
 * Nexora_Notification 的<strong>对外唯一契约</strong>。
 *
 * <p>实施文档 §4.2 允许模块间通过 Public API 通信，因此本包声明为
 * {@link org.springframework.modulith.NamedInterface}。
 * 其它模块（M12 / M13 / M14 …）<strong>只能</strong>依赖本包，
 * 不得引用 {@code domain} / {@code application} / {@code adapter} / {@code infrastructure}
 * 的任何类型。
 *
 * <h2>⚠️ 本包的形状：给「业务模块」用，不是给「运维」用</h2>
 * <p>它只回答一件事：<strong>「替我发一条通知」</strong>。
 *
 * <blockquote>
 * ⚠️ <strong>判据：通知模块是<u>通道</u>，不是<u>规则</u>。</strong>
 * 谁要发、什么时候发，由<strong>业务模块</strong>决定（调本门面）；
 * 本模块只负责「怎么发出去、发了几次、成没成」（{@code 06-event-contract} §四）。
 * </blockquote>
 *
 * <h2>⚠️ 入参<u>不含</u>渲染后的正文</h2>
 * <p>调用方给<strong>模板码 + 变量</strong>，服务端渲染 ——
 * 否则「渲染规则」会有<strong>第二份实现</strong>（{@code 04} §3.2）。
 *
 * <h2>⚠️ 调用方当前为零</h2>
 * <p>M12 / M13 / M14 都未开工（{@code 00-scope} §二 已逐条核实）。
 * 因此<strong>没有任何测试能证明本门面的形状是对的</strong> ——
 * 唯一能做的是把「给谁用、怎么用」写清楚（与 M10 漏 {@code @NamedInterface} 是同一族教训）。
 *
 * <p>⚠️ 本包<strong>建包时</strong>就带了这个声明（不是事后补）——
 * 与 {@code domain/event} 的处理一致（{@code MEMORY.md} 2.21 / 2.24）。
 */
@org.springframework.modulith.NamedInterface("api")
package com.nexora.notification.api;
