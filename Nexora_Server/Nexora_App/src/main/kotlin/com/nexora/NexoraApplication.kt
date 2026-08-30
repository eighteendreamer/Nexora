package com.nexora

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.modulith.Modulith

/**
 * Nexora 企业研发与运维一体化 SaaS 平台
 * 
 * 架构模式：Modular Monolith + DDD Modules + Plugin Architecture
 * 
 * @see <a href="https://spring.io/projects/spring-modulith">Spring Modulith</a>
 */
@Modulith(
    systemName = "Nexora",
    sharedModules = ["com.nexora.core"]
)
@SpringBootApplication
class NexoraApplication {
    companion object {
        @JvmStatic
        fun main(args: Array<String>) {
            runApplication<NexoraApplication>(*args)
        }
    }
}
