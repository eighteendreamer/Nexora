package com.nexora.controller

import com.nexora.core.common.response.Result
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDateTime

/**
 * 健康检查控制器
 */
@RestController
@RequestMapping("/api")
class HealthController {

    /**
     * 健康检查
     */
    @GetMapping("/health")
    fun health(): Result<HealthInfo> {
        return Result.success(
            HealthInfo(
                status = "UP",
                timestamp = LocalDateTime.now(),
                version = "1.0.0-SNAPSHOT"
            )
        )
    }

    data class HealthInfo(
        val status: String,
        val timestamp: LocalDateTime,
        val version: String
    )
}
