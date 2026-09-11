package com.nexora;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.modulith.Modulithic;

/**
 * Nexora 应用入口。
 *
 * <p>架构基线见实施文档 §3：Modular Monolith + Domain-driven Modules + Plugin Architecture。
 * 本类所在包 {@code com.nexora} 即 Spring Modulith 的<strong>主包</strong>，
 * 其直接子包（{@code core}、{@code tenant}、{@code iam} ...）即各应用模块。
 *
 * <p>{@code sharedModules = "core"}：Nexora_Core 提供跨模块共享的平台基础能力，
 * 声明为共享模块以便始终纳入模块集成测试。
 */
@Modulithic(systemName = "Nexora", sharedModules = "core")
@SpringBootApplication
public class NexoraApplication {

    public static void main(String[] args) {
        SpringApplication.run(NexoraApplication.class, args);
    }
}
