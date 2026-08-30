package com.nexora.platform.core.response

data class ApiResponse<T>(
    val code: String = "SUCCESS",
    val message: String = "success",
    val data: T? = null,
    val traceId: String? = null,
)

