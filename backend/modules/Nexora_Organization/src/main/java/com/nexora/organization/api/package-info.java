/**
 * Nexora_Organization 对外契约（Public API）。
 *
 * <p>本包是模块<strong>唯一</strong>对外暴露的部分之一，通过 Spring Modulith 的
 * {@link org.springframework.modulith.NamedInterface} 显式声明。其它模块只能依赖
 * 本包与 {@code com.nexora.organization.domain.event}（集成事件契约），
 * 不得引用 domain.model / application / adapter / infrastructure 下的任何类型。
 */
@org.springframework.modulith.NamedInterface("api")
package com.nexora.organization.api;
