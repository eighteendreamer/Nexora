/**
 * Nexora 身份与访问管理模块。
 *
 * <p>本模块是身份与访问控制的权威来源，回答四个问题：当前请求是谁、
 * 属于哪个租户与企业、能做什么、能操作哪些数据。对外暴露的命名接口有两个：
 * {@code com.nexora.iam.api}（查询门面与只读快照）与
 * {@code com.nexora.iam.domain.event}（集成事件契约）。
 *
 * <p>模块边界与依赖规则见 AGENTS.md 与实施文档 §4。
 */
@org.springframework.modulith.ApplicationModule
package com.nexora.iam;
