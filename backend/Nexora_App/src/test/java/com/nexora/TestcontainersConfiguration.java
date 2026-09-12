package com.nexora;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * 集成测试数据源切换配置。
 *
 * <p>默认（未显式设置 {@code nexora.test.datasource}）启动 PostgreSQL Testcontainer，
 * 由 {@link ServiceConnection} 自动注入数据源连接信息（url / 用户名 / 密码 / 驱动），
 * 保证 CI 与本地开发行为一致，且每次运行都从一个全新的空库开始（Flyway 自动执行
 * {@code classpath:db/migration} 下的迁移脚本）。
 *
 * <p>本地无 Docker 时，显式传入 {@code -Dnexora.test.datasource=local}，本配置不生效，
 * 数据源回退到 {@code application-integration.yml} 中的本地库设置（{@code nexora_test}）。
 *
 * <p><strong>刻意不使用 {@code @Testcontainers(disabledWithoutDocker = true)}</strong>：
 * 该注解会在 Docker 不可用时静默跳过集成测试并报告通过，对质量门禁是危险的。
 * 这里让容器缺失时硬失败，确保集成测试没有被悄悄跳过。
 *
 * <p>镜像使用 major tag {@code postgres:18}（必然存在的稳定 tag），避免锁定到具体
 * minor 版本带来的拉取失败风险。
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    @ConditionalOnProperty(name = "nexora.test.datasource", havingValue = "container", matchIfMissing = true)
    PostgreSQLContainer<?> postgresContainer() {
        return new PostgreSQLContainer<>(DockerImageName.parse("postgres:18"));
    }
}
