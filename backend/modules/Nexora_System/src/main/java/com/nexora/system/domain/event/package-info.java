/**
 * Nexora_System 领域事件，同时作为跨模块的集成事件契约对外暴露。
 *
 * <p>实施文档 §4.2 允许模块间通过 Domain Event 通信，因此本包声明为
 * {@link org.springframework.modulith.NamedInterface}。订阅方（M00 Core、M03 IAM、
 * M05 Audit）只能依赖本包中的事件类型，不得引用 domain.model / domain.repository /
 * domain.service。
 *
 * <p><strong>M01 与 M02 都已踩过「事件包未导出 → 订阅方编译不过、且
 * ApplicationModules.verify() 直接让构建失败」这个坑</strong>，因此本模块首次编码时
 * 就把事件包声明好，不重复第三次。
 *
 * <p><strong>载荷禁令</strong>（实施文档 §57）：事件载荷只含标识与必要标量，
 * 绝不含系统参数的值（可能是第三方 Key）、密码、令牌与会话 id。
 */
@org.springframework.modulith.NamedInterface("events")
package com.nexora.system.domain.event;
