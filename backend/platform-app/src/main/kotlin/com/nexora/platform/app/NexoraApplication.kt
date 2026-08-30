package com.nexora.platform.app

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication(scanBasePackages = ["com.nexora"])
class NexoraApplication

fun main(args: Array<String>) {
    runApplication<NexoraApplication>(*args)
}

