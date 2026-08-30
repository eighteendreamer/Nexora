package com.nexora.platform.app.web

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

data class HealthResponse(
    val status: String,
    val app: String,
)

@RestController
class HealthController {
    @GetMapping("/api/v1/health")
    fun health(): HealthResponse = HealthResponse(
        status = "UP",
        app = "Nexora",
    )
}

