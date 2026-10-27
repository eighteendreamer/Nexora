package com.nexora.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.AbstractIntegrationTest;
import com.nexora.core.tenant.TenantContext;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.application.AuthCommandService;
import com.nexora.iam.application.command.LoginCommand;
import com.nexora.iam.domain.IamErrorCode;
import com.nexora.iam.domain.event.UserLoginFailedEvent;
import com.nexora.iam.domain.model.DisplayName;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.Username;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.iam.domain.service.PasswordEncoder;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 错误登录返回之后，用独立 JDBC 查询验证失败计数已提交。
 *
 * <p>不继承带测试事务的认证基类；每次 MockMvc 请求经过真实服务事务代理。
 * 仅清理本类专用租户的夹具，不清理开发库或其他测试数据。
 */
@SpringBootTest(properties = {
        "nexora.iam.login.max-attempts=3",
        "nexora.iam.login.lock-minutes=7"
})
@AutoConfigureMockMvc
@Import(AuthLoginFailurePersistenceIntegrationTest.FaultConfiguration.class)
class AuthLoginFailurePersistenceIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT = 9_310_081L;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AuthCommandService authCommandService;
    @Autowired
    private FailureProbe failureProbe;

    private long userId;
    private String username;

    @TestConfiguration(proxyBeanMethods = false)
    static class FaultConfiguration {
        @Bean
        FailureProbe failureProbe() {
            return new FailureProbe();
        }
    }

    /** 在真实 save 后的同步事件点注入故障，不替换仓储和事务管理器。 */
    static class FailureProbe {
        private RuntimeException failure;

        @EventListener
        public void onFailure(UserLoginFailedEvent event) {
            if (event.tenantId() == TENANT && failure != null) {
                throw failure;
            }
        }
    }

    @BeforeEach
    void 建立已提交用户() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                .as("本测试不能在外层回滚事务中执行").isFalse();
        clearFixture();
        username = "lock" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        // 随机夹具口令仅在内存中生成，不作为登录请求或报告内容输出。
        User user = User.create(TENANT, Username.of(username), DisplayName.of("锁定提交测试"),
                passwordEncoder.encode(UUID.randomUUID().toString()), null, null, "integration-test");
        userRepository.save(user);
        userId = user.getId();
        assertThat(readState().get("failed_attempts")).isEqualTo(0);
    }

    @AfterEach
    void 清理已提交夹具() {
        failureProbe.failure = null;
        TenantContext.clear();
        clearFixture();
    }

    private void clearFixture() {
        jdbcTemplate.update("DELETE FROM audit.audit_log WHERE tenant_id = ?", TENANT);
        jdbcTemplate.update("DELETE FROM core.iam_user WHERE tenant_id = ?", TENANT);
    }

    private Map<String, Object> readState() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        return jdbcTemplate.queryForMap(
                "SELECT failed_attempts, status, locked_until FROM core.iam_user WHERE tenant_id = ? AND id = ?",
                TENANT, userId);
    }

    private ResultActions wrongLogin() throws Exception {
        return mockMvc.perform(post("/api/v1/iam/auth/login")
                .header("X-Tenant-Id", TENANT)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"intentionally-wrong\"}"));
    }

    @Test
    void 密码错误返回401后计数仍已提交() throws Exception {
        wrongLogin().andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("IAM_INVALID_CREDENTIALS"));

        Map<String, Object> row = readState();
        assertThat(row.get("failed_attempts")).isEqualTo(1);
        assertThat(row.get("status")).isEqualTo("ACTIVE");
        assertThat(row.get("locked_until")).isNull();
    }

    @Test
    void 独立请求达到阈值返回423且锁定已提交() throws Exception {
        for (int attempt = 1; attempt < 3; attempt++) {
            wrongLogin().andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("IAM_INVALID_CREDENTIALS"));
            assertThat(readState().get("failed_attempts")).isEqualTo(attempt);
        }
        Instant before = Instant.now();
        wrongLogin().andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value("IAM_USER_LOCKED"));
        Instant after = Instant.now();

        Map<String, Object> row = readState();
        assertThat(row.get("failed_attempts")).isEqualTo(3);
        assertThat(row.get("status")).isEqualTo("LOCKED");
        assertThat(((Timestamp) row.get("locked_until")).toInstant())
                .isBetween(before.plusSeconds(7 * 60L).minusSeconds(1), after.plusSeconds(7 * 60L).plusSeconds(1));

        // 有效锁定期间不再校验密码、累计次数或延长锁定时间。
        wrongLogin().andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value("IAM_USER_LOCKED"));
        assertThat(readState()).isEqualTo(row);
    }

    @Test
    void 普通业务异常即使同错误码也仍回滚() {
        assertUnexpectedFailureRollsBack(new NexoraException(IamErrorCode.IAM_INVALID_CREDENTIALS));
    }

    @Test
    void 保存后未预期运行时异常仍回滚() {
        assertUnexpectedFailureRollsBack(new IllegalStateException("injected failure after save"));
    }

    private void assertUnexpectedFailureRollsBack(RuntimeException failure) {
        failureProbe.failure = failure;
        TenantContext.set(String.valueOf(TENANT));
        assertThatThrownBy(() -> authCommandService.login(
                TENANT, new LoginCommand(username, "intentionally-wrong"))).isSameAs(failure);
        assertThat(readState().get("failed_attempts")).isEqualTo(0);
        assertThat(readState().get("status")).isEqualTo("ACTIVE");
    }

    @Test
    void 已禁用账号不因登录失败改变计数或状态() throws Exception {
        jdbcTemplate.update("UPDATE core.iam_user SET status = 'DISABLED' WHERE tenant_id = ? AND id = ?",
                TENANT, userId);
        wrongLogin().andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_USER_DISABLED"));

        Map<String, Object> row = readState();
        assertThat(row.get("failed_attempts")).isEqualTo(0);
        assertThat(row.get("status")).isEqualTo("DISABLED");
        assertThat(row.get("locked_until")).isNull();
    }
}
