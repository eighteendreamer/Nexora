/**
 * Nexora_Organization 领域事件，同时作为跨模块的集成事件契约对外暴露。
 *
 * <p>实施文档 §4.2 允许模块间通过 Domain Event 通信，因此本包声明为
 * {@link org.springframework.modulith.NamedInterface}。订阅方（如 Nexora_IAM 订阅
 * {@code EmployeeResignedEvent} 以停用对应账号）只能依赖本包中的事件类型，
 * 不得引用 domain.model / domain.repository / domain.service。
 *
 * <p>事件载荷只含标识与必要标量，不含实体对象（见 {@code 06-event-contract.md}）。
 */
@org.springframework.modulith.NamedInterface("events")
package com.nexora.organization.domain.event;
