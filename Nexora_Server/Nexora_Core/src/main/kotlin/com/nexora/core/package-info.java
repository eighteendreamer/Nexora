/**
 * Nexora 核心基础设施模块
 * 
 * 提供：
 * - 统一异常处理
 * - 统一响应封装
 * - TraceId 管理
 * - 审计基础能力
 * - 权限基础能力
 * - Feature Flag
 * - Module Registry
 * 
 * 本模块为 Shared Module，可被所有业务模块依赖
 */
@org.springframework.lang.NonNullApi
@org.springframework.modulith.ApplicationModule(
    displayName = "Core Infrastructure",
    allowedDependencies = {}
)
package com.nexora.core;
