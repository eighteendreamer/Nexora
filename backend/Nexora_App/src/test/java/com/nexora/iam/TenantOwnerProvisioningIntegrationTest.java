package com.nexora.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.dao.SaTokenDao;
import com.jayway.jsonpath.JsonPath;
import com.nexora.AbstractIntegrationTest;
import com.nexora.iam.application.TenantProvisioningService;
import com.nexora.iam.domain.model.PasswordHash;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.UserRole;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.iam.domain.repository.UserRoleRepository;
import com.nexora.iam.domain.service.PasswordEncoder;
import com.nexora.tenant.application.TenantCommandService;
import com.nexora.tenant.application.command.CreateTenantCommand;
import com.nexora.tenant.domain.event.TenantCreatedEvent;
import com.nexora.tenant.domain.model.Tenant;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 新建租户的所有者能否真正拿到权限——{@code docs/OPEN-DECISIONS.md} O-20 的回归测试。
 *
 * <p>O-20 的根因是 M01 发布的 {@link TenantCreatedEvent} 把 {@code ownerUserId}
 * 硬编码为 {@code null}，于是 M03 的 {@code TenantCreatedListener} 永远跳过
 * {@code TENANT_OWNER} 分配：新建租户的所有者没有任何权限，租户建完即不可用。
 *
 * <p><strong>本类覆盖的正是那条「从未被覆盖的路径」</strong>：其它集成测试都用
 * {@code 建立已登录会话} 直接落库授角色，绕过了「创建租户 → 发布事件 → 自动分配
 * TENANT_OWNER → owner 可操作」这条链，因此缺陷可以长期存在而不被发现。
 *
 * <p><strong>为什么把 owner 账号与租户放在同一事务里建立</strong>：全新租户不可能
 * 预先存在属于它的账号（与 O-17 同源），而 M03 的订阅方在发布方事务<strong>提交后</strong>
 * 才执行、且 {@code iam_user_role.user_id} 对 {@code iam_user} 有外键（账号不存在时
 * 分配写不进去，见 {@code Nexora_IAM/06-event-contract.md} §3.1）。把账号与租户一起
 * 提交，订阅方执行时账号才已存在——这正是真实部署里「owner 账号先于/伴随租户存在」
 * 的等价前置条件，无需任何测试侧的事件伪造。
 *
 * <p>刻意<strong>不加</strong> {@code @Transactional}：{@code @ApplicationModuleListener}
 * 在发布方事务提交后才异步执行，测试自身若包在事务里，提交不会发生、订阅永不触发。
 * 代价是用例数据真实落库，故租户编码用随机值区分。
 */
@AutoConfigureMockMvc
@RecordApplicationEvents
class TenantOwnerProvisioningIntegrationTest extends AbstractIntegrationTest {

    /** 等待异步订阅完成的上限。 */
    private static final Duration WAIT = Duration.ofSeconds(5);

    private static final long POLL_MILLIS = 50L;

    /** 集成测试账号统一密码（满足长度 ≥ 12 且非纯数字/字母）。 */
    private static final String PASSWORD = "Nexora@Test2026";

    /**
     * 所有者账号标识。
     *
     * <p>刻意显式指定：账号标识必须与创建租户时传入的 {@code ownerUserId} 一致，
     * 而账号晚于租户建立、仓储生成的主键无法预先得知（这正是 O-20 的成因）。
     */
    private static final long OWNER_USER_ID = 9_100_801L;

    private static final String OWNER_USERNAME = "o20owner";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TenantCommandService tenantCommandService;

    @Autowired
    private TenantProvisioningService tenantProvisioningService;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private SaTokenDao saTokenDao;

    @Autowired
    private PlatformTransactionManager transactionManager;

    /** 需要显式控制事务边界时使用（{@code @TransactionalEventListener} 只在事务中触发）。 */
    private TransactionTemplate transactionTemplate;

    private String 令牌头 = "nexora-token";

    private String 令牌;

    /**
     * 把 Sa-Token 的会话存储重新绑定到<strong>当前上下文</strong>的实现。
     *
     * <p>与 {@code AuthenticatedApiIntegrationTest} 同因：{@code SaManager} 是 JVM 级全局，
     * 而同一 JVM 里会先后存在多个 {@code ApplicationContext}；上下文停止后它的
     * {@code LettuceConnectionFactory} 进入 STOPPED，登录会以 500 的形式失败。
     * 生产只有一个上下文，这是纯测试夹具层面的适配，不改变任何被测行为。
     */
    @BeforeEach
    void 绑定当前上下文() {
        SaManager.setSaTokenDao(saTokenDao);
        transactionTemplate = new TransactionTemplate(transactionManager);
    }

    // ------------------------------------------------------------ 用例

    @Test
    @DisplayName("创建租户应发布带真实 ownerUserId 的创建事件（O-20 根因）")
    void 创建租户应发布带真实所有者的创建事件(ApplicationEvents events) {
        String code = 唯一编码();
        Tenant tenant = 创建租户(code);

        TenantCreatedEvent event = 捕获创建事件(events, tenant.getId(), code);

        assertThat(event.ownerUserId())
                .as("owner 不能在事件里被硬编码为 null，否则 M03 永远不会分配 TENANT_OWNER")
                .isEqualTo(String.valueOf(OWNER_USER_ID));
        assertThat(event.code()).isEqualTo(code);
        assertThat(event.tenantId()).isEqualTo(tenant.getId());
    }

    @Test
    @DisplayName("创建租户后 owner 可立即在该租户内操作，而不是 403")
    void 创建租户后所有者可立即在该租户内操作(ApplicationEvents events) throws Exception {
        String code = 唯一编码();
        long tenantId = 创建租户并建立所有者账号(code, events);

        等待所有者分配(tenantId);

        // 以 owner 身份登录该租户，调用需要租户权限（iam:user:view）的接口。
        // 修复前 owner 没有任何权限，这里恒为 403 FORBIDDEN。
        登录(tenantId);
        mockMvc.perform(get("/api/v1/iam/users")
                        .header(令牌头, 令牌)
                        .header("X-Tenant-Id", String.valueOf(tenantId)))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("重复投递租户创建事件不产生第二条所有者分配")
    void 重复投递不产生第二条所有者分配(ApplicationEvents events) {
        String code = 唯一编码();
        long tenantId = 创建租户并建立所有者账号(code, events);
        等待所有者分配(tenantId);

        // 再投递一次同一事件，并直接调用供给服务：异步投递无法保证「此刻已执行完」，
        // 直接调用才能确定性地走到判重分支（订阅方就是委托给它）
        TenantCreatedEvent created = 捕获创建事件(events, tenantId, code);
        transactionTemplate.executeWithoutResult(status -> eventPublisher.publishEvent(created));
        assertThat(tenantProvisioningService.provisionTenantOwner(
                        tenantId, String.valueOf(OWNER_USER_ID)))
                .as("分配已存在时应返回空，而不是再写一条")
                .isEmpty();

        List<UserRole> assignments = userRoleRepository.findByUser(tenantId, OWNER_USER_ID);
        assertThat(assignments).hasSize(1);
        assertThat(assignments.get(0).roleId()).isEqualTo(所有者角色Id(tenantId));
        assertThat(assignments.get(0).scopeId()).isEqualTo(tenantId);
    }

    // ------------------------------------------------------------ 夹具

    private static String 唯一编码() {
        return "o20-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private Tenant 创建租户(String code) {
        return tenantCommandService.createTenant(
                new CreateTenantCommand(code, "O-20 测试租户", String.valueOf(OWNER_USER_ID), null),
                "o20-test");
    }

    /**
     * 创建租户，并在<strong>同一事务</strong>内为该租户建立 owner 账号。
     *
     * <p>同一事务是有意为之，原因见类注释：订阅方在提交后才执行，账号必须与租户
     * 一起提交，订阅方执行时它才已存在。
     *
     * @return 新建租户的标识
     */
    private long 创建租户并建立所有者账号(String code, ApplicationEvents events) {
        long[] tenantIdHolder = new long[1];
        transactionTemplate.executeWithoutResult(status -> {
            Tenant tenant = 创建租户(code);
            tenantIdHolder[0] = tenant.getId();
            建立所有者账号(tenant.getId());
        });
        return tenantIdHolder[0];
    }

    private TenantCreatedEvent 捕获创建事件(ApplicationEvents events, long tenantId, String code) {
        return events.stream(TenantCreatedEvent.class)
                .filter(candidate -> candidate.tenantId() == tenantId)
                .findFirst()
                .orElseThrow(() -> new AssertionError("未捕获到 TenantCreatedEvent，租户=" + code));
    }

    /**
     * 在指定租户内建立 owner 账号，主键显式指定为 {@link #OWNER_USER_ID}。
     *
     * <p>显式主键的原因见 {@link #OWNER_USER_ID}；先删后插是为了让用例在共享测试库上
     * 可重复执行（{@code iam_user_role} 对 {@code iam_user} 是 ON DELETE CASCADE，
     * 删账号即连带清掉旧分配）。
     */
    private void 建立所有者账号(long tenantId) {
        PasswordHash hash = passwordEncoder.encode(PASSWORD);
        jdbcTemplate.update("DELETE FROM core.iam_user WHERE id = ?", OWNER_USER_ID);
        jdbcTemplate.update(
                "INSERT INTO core.iam_user"
                        + " (id, tenant_id, username, display_name, password_hash, status)"
                        + " VALUES (?, ?, ?, ?, ?, 'ACTIVE')",
                OWNER_USER_ID,
                tenantId,
                OWNER_USERNAME,
                "O-20 所有者",
                hash.value());
    }

    private void 等待所有者分配(long tenantId) {
        Instant deadline = Instant.now().plus(WAIT);
        while (userRoleRepository.findByUser(tenantId, OWNER_USER_ID).isEmpty()
                && Instant.now().isBefore(deadline)) {
            暂停(POLL_MILLIS);
        }
        assertThat(userRoleRepository.findByUser(tenantId, OWNER_USER_ID))
                .as("租户创建后应自动为 owner 分配 TENANT_OWNER")
                .isNotEmpty();
    }

    private long 所有者角色Id(long tenantId) {
        return roleRepository
                .findByCode(tenantId, RoleCode.of(TenantProvisioningService.TENANT_OWNER_CODE))
                .orElseThrow(() -> new AssertionError("内置角色 TENANT_OWNER 未建立，租户=" + tenantId))
                .getId();
    }

    /**
     * 走真实登录接口取令牌。
     *
     * <p>租户由 {@code X-Tenant-Id} 解析（O-1），登录名在租户内唯一，
     * 因此这里必须带上目标租户，与真实调用链一致。
     */
    private void 登录(long tenantId) throws Exception {
        String body =
                """
                {"username":"%s","password":"%s"}
                """.formatted(OWNER_USERNAME, PASSWORD);

        String json = mockMvc.perform(post("/api/v1/iam/auth/login")
                        .header("X-Tenant-Id", String.valueOf(tenantId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        令牌头 = JsonPath.read(json, "$.data.tokenName");
        令牌 = JsonPath.read(json, "$.data.token");
    }

    private static void 暂停(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("等待被中断", ex);
        }
    }
}
