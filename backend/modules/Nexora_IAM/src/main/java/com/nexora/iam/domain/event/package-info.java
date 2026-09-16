/**
 * Nexora_IAM 领域事件，同时作为跨模块的集成事件契约对外暴露。
 *
 * <p>实施文档 §4.2 允许模块间通过 Domain Event 通信，因此本包声明为
 * {@link org.springframework.modulith.NamedInterface}。订阅方（M02 Organization、
 * M05 Audit、M06 Project）只能依赖本包中的事件类型，不得引用
 * domain.model / domain.repository / domain.service。
 *
 * <p><strong>凭据禁令</strong>（实施文档 §57）：事件载荷只含标识与必要标量，
 * 绝不含密码、密码散列、令牌与会话 id。
 */
@org.springframework.modulith.NamedInterface("events")
package com.nexora.iam.domain.event;
