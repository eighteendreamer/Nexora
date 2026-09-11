/**
 * Nexora 平台核心模块。
 *
 * <p>本模块承载跨业务模块共享的<strong>平台基础能力</strong>，不承载任何业务规则：
 * 统一响应、统一异常、TraceId、模块注册、Feature Flag、审计与权限的基础抽象。
 *
 * <p>声明为 {@code Type.OPEN}：允许各业务模块访问其内部类型（见实施文档 §4.2，
 * 模块之间只允许通过 Public API / Domain Event / Infrastructure Adapter 通信，
 * 本模块属于被共享的基础设施层）。
 *
 * <p>注意：审计与权限在此<strong>只提供抽象与注解</strong>，具体实现分别归属
 * Nexora_Audit（M05）与 Nexora_IAM（M03）模块。
 */
@org.springframework.modulith.ApplicationModule(type = org.springframework.modulith.ApplicationModule.Type.OPEN)
package com.nexora.core;
