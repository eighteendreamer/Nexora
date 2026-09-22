package com.nexora.iam;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.nexora.AbstractIntegrationTest;
import com.nexora.core.tenant.TenantContext;
import com.nexora.iam.domain.model.PasswordHash;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.Username;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.iam.domain.service.PasswordEncoder;
import com.nexora.iam.infrastructure.BootstrapPasswordGenerator;
import com.nexora.iam.infrastructure.PlatformAdminBootstrapInitializer;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * 平台管理员引导的<strong>密码来源与凭据纪律</strong>集成测试（O-17）。
 *
 * <p>与 {@link PlatformAdminBootstrapIntegrationTest} 分开成两个上下文，是因为本类要把
 * {@code nexora.iam.bootstrap.admin-password} 设上——属性不同即不同的
 * {@code ApplicationContext}，无法与「未配置」的用例共用一个。
 * 「生成的随机密码能走真实登录接口登录」由那个类覆盖；本类专注两件事：
 * <ol>
 *   <li>配置提供的密码<strong>确实被采用</strong>（而不是被忽略后另生成一个）；</li>
 *   <li>配置提供的密码<strong>不出现在日志里</strong>，日志只说明来源。</li>
 * </ol>
 *
 * <p><strong>测试里不出现任何密码字面量</strong>：配置值由
 * {@link BootstrapPasswordGenerator} 在运行时生成，再经 {@link DynamicPropertySource}
 * 注入。写一个「测试专用密码」常量看着无害，但那正是「把密码写进测试」——
 * 一旦有人照抄这段代码做示例，硬编码密码就进了仓库。
 */
@SpringBootTest(properties = "nexora.iam.bootstrap.admin-username="
        + PlatformAdminBootstrapConfiguredPasswordIntegrationTest.ADMIN_USERNAME)
@Transactional
class PlatformAdminBootstrapConfiguredPasswordIntegrationTest extends AbstractIntegrationTest {

    /** 配置指定的引导登录名，用来证明 {@code admin-username} 真的生效。 */
    static final String ADMIN_USERNAME = "bootstrap-admin";

    /** 运行时生成的「配置提供的密码」，不出现在任何源码字面量里。 */
    private static final String CONFIGURED_PASSWORD = BootstrapPasswordGenerator.generate();

    @DynamicPropertySource
    static void 提供引导密码(DynamicPropertyRegistry registry) {
        registry.add("nexora.iam.bootstrap.admin-password", () -> CONFIGURED_PASSWORD);
    }

    @Autowired
    private PlatformAdminBootstrapInitializer initializer;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void 清空账号并绑定平台租户() {
        jdbcTemplate.update("DELETE FROM core.iam_user");
        TenantContext.set(String.valueOf(Role.PLATFORM_TENANT_ID));
    }

    @AfterEach
    void 清理租户上下文() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("配置提供密码时：采用配置值，且日志只说明来源、不输出密码本身")
    void 配置的密码被采用且不进入日志() {
        ListAppender<ILoggingEvent> logs = PlatformAdminBootstrapLogs.start();
        List<String> messages;
        try {
            initializer.initialize();
            messages = PlatformAdminBootstrapLogs.messages(logs);
        } finally {
            PlatformAdminBootstrapLogs.stop(logs);
        }

        // 采用的是配置值：库里存的就是它的散列
        PasswordHash storedHash = userRepository
                .findByUsername(Role.PLATFORM_TENANT_ID, Username.of(ADMIN_USERNAME))
                .orElseThrow(() -> new AssertionError("引导未使用配置的登录名建立账号"))
                .getPasswordHash();
        assertThat(passwordEncoder.matches(CONFIGURED_PASSWORD, storedHash))
                .as("配置提供的密码必须被采用")
                .isTrue();

        // 凭据纪律：说明来源可以，输出密码不行
        assertThat(messages).anyMatch(message -> message.contains("已使用配置提供的密码"));
        assertThat(String.join("\n", messages))
                .as("配置提供的密码禁止进入日志（日志会被收集与留存）")
                .doesNotContain(CONFIGURED_PASSWORD);
        assertThat(messages)
                .as("有配置值时不得再生成并打印随机密码")
                .noneMatch(message -> message.contains("初始密码："));
    }
}
