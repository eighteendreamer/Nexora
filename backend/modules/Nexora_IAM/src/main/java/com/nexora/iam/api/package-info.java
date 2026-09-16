/**
 * Nexora_IAM 对外契约（Public API）。
 *
 * <p>本包与 {@code com.nexora.iam.domain.event}（集成事件契约）是模块
 * <strong>唯一</strong>对外暴露的部分，通过 Spring Modulith 的
 * {@link org.springframework.modulith.NamedInterface} 显式声明。
 * 其它模块只能依赖这两个命名接口，不得引用 domain.model / application /
 * adapter / infrastructure 下的任何类型——该约束由架构测试强制。
 *
 * <p>快照类只含标识与必要标量，<strong>绝不含密码散列</strong>。
 */
@org.springframework.modulith.NamedInterface("api")
package com.nexora.iam.api;
