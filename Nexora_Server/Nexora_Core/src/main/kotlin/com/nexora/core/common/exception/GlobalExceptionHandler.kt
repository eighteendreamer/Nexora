package com.nexora.core.common.exception

import com.nexora.core.common.response.Result
import io.github.oshai.kotlinlogging.KotlinLogging
import jakarta.validation.ConstraintViolationException
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.validation.BindException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException

private val logger = KotlinLogging.logger {}

/**
 * 全局异常处理器
 */
@RestControllerAdvice
class GlobalExceptionHandler {

    /**
     * 业务异常
     */
    @ExceptionHandler(NexoraException::class)
    fun handleNexoraException(ex: NexoraException): ResponseEntity<Result<Nothing>> {
        logger.warn(ex) { "业务异常: ${ex.message}" }
        return ResponseEntity
            .status(HttpStatus.BAD_REQUEST)
            .body(Result.error(ex.code, ex.message))
    }

    /**
     * 资源未找到
     */
    @ExceptionHandler(ResourceNotFoundException::class)
    fun handleResourceNotFoundException(ex: ResourceNotFoundException): ResponseEntity<Result<Nothing>> {
        logger.warn(ex) { "资源未找到: ${ex.message}" }
        return ResponseEntity
            .status(HttpStatus.NOT_FOUND)
            .body(Result.error(ex.code, ex.message))
    }

    /**
     * 权限不足
     */
    @ExceptionHandler(InsufficientPermissionException::class)
    fun handleInsufficientPermissionException(ex: InsufficientPermissionException): ResponseEntity<Result<Nothing>> {
        logger.warn(ex) { "权限不足: ${ex.message}" }
        return ResponseEntity
            .status(HttpStatus.FORBIDDEN)
            .body(Result.error(ex.code, ex.message))
    }

    /**
     * 参数校验异常
     */
    @ExceptionHandler(
        MethodArgumentNotValidException::class,
        BindException::class,
        ConstraintViolationException::class
    )
    fun handleValidationException(ex: Exception): ResponseEntity<Result<Nothing>> {
        val message = when (ex) {
            is MethodArgumentNotValidException -> {
                ex.bindingResult.fieldErrors
                    .joinToString("; ") { "${it.field}: ${it.defaultMessage}" }
            }
            is BindException -> {
                ex.bindingResult.fieldErrors
                    .joinToString("; ") { "${it.field}: ${it.defaultMessage}" }
            }
            is ConstraintViolationException -> {
                ex.constraintViolations
                    .joinToString("; ") { "${it.propertyPath}: ${it.message}" }
            }
            else -> "参数校验失败"
        }
        logger.warn(ex) { "参数校验异常: $message" }
        return ResponseEntity
            .status(HttpStatus.BAD_REQUEST)
            .body(Result.error("VALIDATION_ERROR", message))
    }

    /**
     * 参数类型不匹配
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException::class)
    fun handleTypeMismatch(ex: MethodArgumentTypeMismatchException): ResponseEntity<Result<Nothing>> {
        val message = "参数 ${ex.name} 类型错误，期望 ${ex.requiredType?.simpleName}"
        logger.warn(ex) { "参数类型不匹配: $message" }
        return ResponseEntity
            .status(HttpStatus.BAD_REQUEST)
            .body(Result.error("TYPE_MISMATCH", message))
    }

    /**
     * 未知异常
     */
    @ExceptionHandler(Exception::class)
    fun handleException(ex: Exception): ResponseEntity<Result<Nothing>> {
        logger.error(ex) { "系统异常: ${ex.message}" }
        return ResponseEntity
            .status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(Result.error("INTERNAL_ERROR", "系统内部错误"))
    }
}
