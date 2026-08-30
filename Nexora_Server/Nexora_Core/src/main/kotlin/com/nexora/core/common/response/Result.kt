package com.nexora.core.common.response

import com.fasterxml.jackson.annotation.JsonInclude

/**
 * 统一响应结果封装
 * 
 * @param T 数据类型
 * @property code 响应码
 * @property message 响应消息
 * @property data 响应数据
 * @property traceId 追踪ID
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
data class Result<T>(
    val code: String,
    val message: String,
    val data: T? = null,
    val traceId: String? = null
) {
    companion object {
        private const val SUCCESS_CODE = "SUCCESS"
        private const val ERROR_CODE = "ERROR"
        
        /**
         * 成功响应（无数据）
         */
        fun <T> success(): Result<T> {
            return Result(
                code = SUCCESS_CODE,
                message = "success"
            )
        }
        
        /**
         * 成功响应（带数据）
         */
        fun <T> success(data: T): Result<T> {
            return Result(
                code = SUCCESS_CODE,
                message = "success",
                data = data
            )
        }
        
        /**
         * 成功响应（自定义消息）
         */
        fun <T> success(message: String, data: T? = null): Result<T> {
            return Result(
                code = SUCCESS_CODE,
                message = message,
                data = data
            )
        }
        
        /**
         * 失败响应
         */
        fun <T> error(message: String): Result<T> {
            return Result(
                code = ERROR_CODE,
                message = message
            )
        }
        
        /**
         * 失败响应（自定义错误码）
         */
        fun <T> error(code: String, message: String): Result<T> {
            return Result(
                code = code,
                message = message
            )
        }
    }
}
