package com.nexora.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.jayway.jsonpath.JsonPath;
import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.core.tenant.TenantContext;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.UserStatus;
import com.nexora.iam.domain.model.Username;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.iam.domain.service.PasswordEncoder;
import com.nexora.iam.domain.service.PasswordPolicy;
import com.nexora.iam.infrastructure.BootstrapPasswordGenerator;
import com.nexora.iam.infrastructure.IamBootstrapInitializer;
import com.nexora.iam.infrastructure.PlatformAdminBootstrapInitializer;
import com.nexora.iam.infrastructure.PlatformAdminProvisioner;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 平台管理员引导集成测试（{@code docs/OPEN-DECISIONS.md} O-17）。
 *
 * <p><strong>本类补的是「从未被覆盖的路径」</strong>：此前所有集成测试都直接落仓储建账号、
 * 再落分配授角色，于是「一套全新部署能不能登进去」从来没有被验证过——引导逻辑写得再对，
 * 也没人证明过它真的能产出一个可登录的管理员。因此这里的断言刻意走<strong>真实登录接口</strong>
 * （{@code POST /api/v1/iam/auth/login}），而不是直接查库比对。
 *
 * <p>继承 {@link AuthenticatedApiIntegrationTest} 而非 {@code AbstractIntegrationTest}：
 * 只为复用它的 MockMvc 与 Sa-Token 会话存储重绑定（多上下文并存时，
 * 会话存储会指向已停止的上下文，登录会以 500 的形式失败）。
 * 本类<strong>不使用</strong>它的登录夹具 {@code 建立已登录会话}——那正是 O-17 指出的绕过路径。
 *
 * <p>类级 {@code @Transactional}：测试库是共享的（本地模式不做清理），
 * 用例需要「系统内一个用户都没有」这个前提，只能在事务内清空账号表并依赖回滚复原，
 * 否则会真的删掉别人环境里的数据。唯一约束那条用例需要跨连接可见性，
 * 单独标了 {@code @Transactional(propagation = NOT_SUPPORTED)}。
 */
class PlatformAdminBootstrapIntegrationTest extends AuthenticatedApiIntegrationTest {

    /** 平台保留租户：引导建立的账号归属此处（{@code Role.PLATFORM_TENANT_ID}）。 */
    private static final long PLATFORM_TENANT_ID = Role.PLATFORM_TENANT_ID;

    /** 默认的引导登录名，与 {@code nexora.iam.bootstrap.admin-username} 的默认值一致。 */
    private static final String ADMIN_USERNAME = "admin";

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
        // iam_user_role 对 iam_user 是 ON DELETE CASCADE，删账号即可连带清掉分配
        jdbcTemplate.update("DELETE FROM core.iam_user");
        TenantContext.set(String.valueOf(PLATFORM_TENANT_ID));
    }

    @AfterEach
    void 清理租户上下文() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("全新部署：引导建立平台管理员，可用一次性输出的随机密码走真实登录接口登录")
    void 引导建立的管理员可真实登录() throws Exception {
        ListAppender<ILoggingEvent> logs = PlatformAdminBootstrapLogs.start();
        String oneTimePassword;
        try {
            initializer.initialize();
            oneTimePassword = PlatformAdminBootstrapLogs.oneTimePassword(logs);
        } finally {
            PlatformAdminBootstrapLogs.stop(logs);
        }

        User admin = userRepository
                .findByUsername(PLATFORM_TENANT_ID, Username.of(ADMIN_USERNAME))
                .orElseThrow(() -> new AssertionError("引导未建立管理员账号"));
        assertThat(admin.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(admin.getDisplayName().value())
                .isEqualTo(PlatformAdminProvisioner.ADMIN_DISPLAY_NAME);

        String json = 登录(ADMIN_USERNAME, oneTimePassword);

        // 角色绑定真的生效：登录结果里带 PLATFORM_ADMIN，且权限点已展开
        assertThat(读字符串列表(json, "$.data.roles")).contains("PLATFORM_ADMIN");
        assertThat(读字符串列表(json, "$.data.permissions")).contains("iam:user:manage");
        // 登录响应不得回显密码
        assertThat(json).doesNotContain(oneTimePassword);
    }

    @Test
    @DisplayName("幂等：已有用户时再次引导既不新建账号，也不改动已有管理员的密码")
    void 已有用户时跳过引导且不改密码() throws Exception {
        ListAppender<ILoggingEvent> first = PlatformAdminBootstrapLogs.start();
        String originalPassword;
        try {
            initializer.initialize();
            originalPassword = PlatformAdminBootstrapLogs.oneTimePassword(first);
        } finally {
            PlatformAdminBootstrapLogs.stop(first);
        }
        long usersAfterFirstRun = userRepository.countAll();
        String hashAfterFirstRun = 密码散列();

        // 第二次触发等价于「重启一次」：已有用户，必须原样跳过
        ListAppender<ILoggingEvent> second = PlatformAdminBootstrapLogs.start();
        List<String> secondRunLogs;
        try {
            initializer.initialize();
            secondRunLogs = PlatformAdminBootstrapLogs.messages(second);
        } finally {
            PlatformAdminBootstrapLogs.stop(second);
        }

        assertThat(secondRunLogs).anyMatch(message -> message.contains("跳过引导"));
        assertThat(secondRunLogs)
                .as("跳过时不得再打印任何密码")
                .noneMatch(message -> message.contains("初始密码："));

        assertThat(userRepository.countAll()).isEqualTo(usersAfterFirstRun);
        assertThat(密码散列())
                .as("引导被跳过时密码散列必须逐字节不变")
                .isEqualTo(hashAfterFirstRun);
        // 密码本身仍然可用：证明「没被覆盖」不是靠巧合
        assertThat(passwordEncoder.matches(
                        originalPassword,
                        userRepository
                                .findByUsername(PLATFORM_TENANT_ID, Username.of(ADMIN_USERNAME))
                                .orElseThrow()
                                .getPasswordHash()))
                .isTrue();
    }

    @Test
    @DisplayName("并发兜底：登录名唯一约束保证第二个同名管理员写不进来")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 唯一约束兜底拒绝第二个同名管理员() {
        // 引导判断「用户表为空」与写入不在同一个原子操作里，多实例同时启动时两个进程
        // 都可能通过判断。真正兜底的是数据库唯一约束 uk_iam_user_username，
        // 本用例验证它确实存在——去掉它，并发安全会静默消失。
        // 刻意不用测试事务：唯一冲突会让 PostgreSQL 把整个事务置为 aborted，
        // 后续断言与清理都会连带失败；autocommit 下每条语句彼此独立。
        String insert =
                "INSERT INTO core.iam_user (tenant_id, username, display_name, password_hash, status)"
                        + " VALUES (?, ?, ?, ?, ?)";
        Object[] row = {PLATFORM_TENANT_ID, ADMIN_USERNAME, "并发探测", "probe-not-a-hash", "ACTIVE"};
        jdbcTemplate.update(
                "DELETE FROM core.iam_user WHERE tenant_id = ? AND username = ?",
                PLATFORM_TENANT_ID,
                ADMIN_USERNAME);
        try {
            jdbcTemplate.update(insert, row);
            assertThatThrownBy(() -> jdbcTemplate.update(insert, row))
                    .as("同租户同登录名必须被唯一约束拒绝")
                    .isInstanceOf(DataIntegrityViolationException.class);
        } finally {
            jdbcTemplate.update(
                    "DELETE FROM core.iam_user WHERE tenant_id = ? AND username = ?",
                    PLATFORM_TENANT_ID,
                    ADMIN_USERNAME);
        }
    }

    @Test
    @DisplayName("引导必须在 IAM 权限与角色初始化之后执行（顺序失效会静默产出空权限管理员）")
    void 引导顺序在IAM初始化之后() throws Exception {
        assertThat(监听顺序(PlatformAdminBootstrapInitializer.class))
                .as("引导器必须晚于 IamBootstrapInitializer 执行")
                .isGreaterThan(监听顺序(IamBootstrapInitializer.class));
    }

    @Test
    @DisplayName("未配置密码时生成的随机密码满足密码策略且大小写数字符号齐备")
    void 生成的随机密码满足强度要求() {
        String password = BootstrapPasswordGenerator.generate();

        assertThat(password).hasSize(BootstrapPasswordGenerator.LENGTH);
        assertThat(password.chars().anyMatch(Character::isUpperCase)).isTrue();
        assertThat(password.chars().anyMatch(Character::isLowerCase)).isTrue();
        assertThat(password.chars().anyMatch(Character::isDigit)).isTrue();
        assertThat(password.chars().anyMatch(c -> !Character.isLetterOrDigit(c))).isTrue();
        // 走的是与业务完全相同的策略对象，避免「测试自己定了一套强度标准」
        assertThatCode(() -> PasswordPolicy.withDefaults().validate(password))
                .doesNotThrowAnyException();
    }

    // ------------------------------------------------------------ 内部

    /**
     * 走真实登录接口取令牌。
     *
     * <p>密码要么来自 {@link BootstrapPasswordGenerator}（字符集已剔除引号与反斜杠），
     * 要么来自测试自己生成的配置值，因此拼 JSON 时无需转义。
     */
    private String 登录(String username, String password) throws Exception {
        String body = """
                {"username":"%s","password":"%s"}
                """.formatted(username, password);
        return mockMvc.perform(post("/api/v1/iam/auth/login")
                        .header("X-Tenant-Id", String.valueOf(PLATFORM_TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private List<String> 读字符串列表(String json, String path) {
        return JsonPath.read(json, path);
    }

    /**
     * 取监听方法的 {@code @Order} 值。
     *
     * <p>刻意用 Spring 自己解析顺序的同一 API（{@code ApplicationListenerMethodAdapter}
     * 内部就是 {@code AnnotatedElementUtils.findMergedAnnotation(method, Order.class)}），
     * 且刻意<strong>看方法</strong>而不是类：标在类上的 {@code @Order} 对事件监听无效，
     * 而那正是最容易犯的错。缺省值与 Spring 一致（{@link Ordered#LOWEST_PRECEDENCE}）。
     */
    private static int 监听顺序(Class<?> listenerType) throws Exception {
        Order order = AnnotatedElementUtils.findMergedAnnotation(
                listenerType.getMethod("initialize"), Order.class);
        return order == null ? Ordered.LOWEST_PRECEDENCE : order.value();
    }

    private String 密码散列() {
        return userRepository
                .findByUsername(PLATFORM_TENANT_ID, Username.of(ADMIN_USERNAME))
                .orElseThrow(() -> new AssertionError("管理员账号不存在"))
                .getPasswordHash()
                .value();
    }
}
