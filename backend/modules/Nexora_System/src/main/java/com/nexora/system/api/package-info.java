/**
 * Nexora_System 对外契约（Public API）。
 *
 * <p>本包与 {@code com.nexora.system.domain.event}（集成事件契约）是模块
 * <strong>唯一</strong>对外暴露的部分，通过 Spring Modulith 的
 * {@link org.springframework.modulith.NamedInterface} 显式声明。
 * 其它模块只能依赖这两个命名接口，不得引用 domain.model / application /
 * adapter / infrastructure 下的任何类型。
 *
 * <p><strong>本包不暴露领域内部类型</strong>：领域模型一旦被其它模块直接引用，
 * 本模块的重构就会变成跨模块的破坏性变更。因此本包只暴露门面接口、快照
 * （如 {@link com.nexora.system.api.MenuSnapshot}）与共享契约类型。
 *
 * <p>{@link com.nexora.core.config.ResolvedConfig} 与
 * {@link com.nexora.core.config.ConfigOrigin} 定义在 {@code Nexora_Core}，
 * 由本包与 {@code com.nexora.system.domain.model} <strong>共同引用同一份</strong>。
 * 这两个类型曾在本包与 {@code domain.model} 下各定义一份（同名同实现，
 * 调用方只能靠全限定名区分），现已上提到 Core：Core 是所有模块都能依赖的
 * 平台基础层，api 包引用它不违反「模块只暴露 api」的边界；
 * 而两份同名类型并存本身才是设计瑕疵——转换代码不得不写全限定名，
 * 且两侧一旦各自演进就会出现「同一个值被归到不同来源」。
 *
 * <p><strong>所有配置读取必须走本包的门面</strong>：这是「两级配置的回落逻辑
 * 只有一处实现」的落地手段。若允许各模块直接查表，回落语义迟早各写一套，
 * 而这类 bug 只在特定租户下复现，极难排查。
 */
@org.springframework.modulith.NamedInterface("api")
package com.nexora.system.api;
