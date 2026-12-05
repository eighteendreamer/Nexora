package com.nexora;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

/**
 * Nacos 默认启用配置的静态守卫。
 *
 * <p>验证三件事：
 * <ol>
 *   <li>{@code application.yml} 将 {@code spring.profiles.default} 设为 {@code nacos}，
 *       使应用默认启动即接入 Nacos 3 服务发现与配置中心；</li>
 *   <li>{@code application-nacos.yml} 启用 discovery 与 config，并声明
 *       {@code optional:nacos:${spring.application.name}.yaml} 配置导入；</li>
 *   <li>基础 {@code application.yml} 中的 {@code nacos.*.enabled} 仍为 {@code false}，
 *       确保 {@code @ActiveProfiles("integration")} 等非 nacos 场景不连接外部 Nacos。</li>
 * </ol>
 */
class NacosDefaultProfileTest {

    private final YamlPropertySourceLoader loader = new YamlPropertySourceLoader();

    @Test
    @DisplayName("application.yml 默认激活 nacos profile 且基础兜底保持关闭")
    void 默认激活nacos且非nacos环境不受影响() throws Exception {
        PropertySource<?> base = loadSingle("application.yml");

        assertThat(base.getProperty("spring.profiles.default")).isEqualTo("nacos");
        assertThat(base.getProperty("spring.cloud.nacos.discovery.enabled")).isEqualTo(false);
        assertThat(base.getProperty("spring.cloud.nacos.config.enabled")).isEqualTo(false);
    }

    @Test
    @DisplayName("application-nacos.yml 启用服务发现、配置中心与可选导入")
    void nacosProfile启用发现与配置() throws Exception {
        PropertySource<?> nacos = loadSingle("application-nacos.yml");

        assertThat(nacos.getProperty("spring.cloud.nacos.discovery.enabled")).isEqualTo(true);
        assertThat(nacos.getProperty("spring.cloud.nacos.config.enabled")).isEqualTo(true);
        assertThat(nacos.getProperty("spring.config.import[0]"))
                .isEqualTo("optional:nacos:${spring.application.name}.yaml");
    }

    private PropertySource<?> loadSingle(String resourceName) throws Exception {
        List<PropertySource<?>> sources =
                loader.load(resourceName, new ClassPathResource(resourceName));
        assertThat(sources).hasSize(1);
        return sources.get(0);
    }
}
