package com.nexora.core.common.exception

/**
 * Nexora 业务异常基类
 * 
 * @property code 错误码
 * @property message 错误消息
 * @property cause 原始异常
 */
open class NexoraException(
    val code: String,
    override val message: String,
    override val cause: Throwable? = null
) : RuntimeException(message, cause)

/**
 * 资源未找到异常
 */
class ResourceNotFoundException(
    message: String,
    cause: Throwable? = null
) : NexoraException("RESOURCE_NOT_FOUND", message, cause)

/**
 * 业务规则异常
 */
class BusinessRuleException(
    message: String,
    cause: Throwable? = null
) : NexoraException("BUSINESS_RULE_VIOLATION", message, cause)

/**
 * 权限不足异常
 */
class InsufficientPermissionException(
    message: String = "权限不足",
    cause: Throwable? = null
) : NexoraException("INSUFFICIENT_PERMISSION", message, cause)

/**
 * 参数校验异常
 */
class ValidationException(
    message: String,
    cause: Throwable? = null
) : NexoraException("VALIDATION_ERROR", message, cause)

/**
 * 租户隔离异常
 */
class TenantIsolationException(
    message: String = "租户隔离验证失败",
    cause: Throwable? = null
) : NexoraException("TENANT_ISOLATION_VIOLATION", message, cause)
