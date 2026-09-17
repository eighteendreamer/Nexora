/**
 * Nexora_System 对外契约（Public API）。
 *
 * <p>本包与 {@code com.nexora.system.domain.event}（集成事件契约）是模块
 * <strong>唯一</strong>对外暴露的部分，通过 Spring Modulith 的
 * {@link org.springframework.modulith.NamedInterface} 显式声明。
 * 其它模块只能依赖这两个命名接口，不得引用 domain.model / application /
 * adapter / infrastructure 下的任何类型。
 *
 * <p><strong>本包只依赖 JDK 类型</strong>（与 M01 / M02 / M03 的 api 包一致）：
 * 领域模型一旦被其它模块直接引用，本模块的重构就会变成跨模块的破坏性变更。
 * 因此 {@link com.nexora.system.api.ResolvedConfig} 与
 * {@link com.nexora.system.api.ConfigOrigin} 是<strong>本包自己的契约类型</strong>，
 * 由 {@code application} / {@code infrastructure} 中的门面实现把领域对象转换过来，
 * 而不是把 {@code com.nexora.system.domain.model} 下的同名类型直接暴露出去。
 *
 * <p><strong>所有配置读取必须走本包的门面</strong>：这是「两级配置的回落逻辑
 * 只有一处实现」的落地手段。若允许各模块直接查表，回落语义迟早各写一套，
 * 而这类 bug 只在特定租户下复现，极难排查。
 */
@org.springframework.modulith.NamedInterface("api")
package com.nexora.system.api;
