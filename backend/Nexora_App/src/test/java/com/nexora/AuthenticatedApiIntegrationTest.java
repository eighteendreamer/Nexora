package com.nexora;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.dao.SaTokenDao;
import com.jayway.jsonpath.JsonPath;
import com.nexora.core.tenant.TenantContext;
import com.nexora.iam.domain.model.DataScopeType;
import com.nexora.iam.domain.model.DisplayName;
import com.nexora.iam.domain.model.Email;
import com.nexora.iam.domain.model.Phone;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.UserRole;
import com.nexora.iam.domain.model.Username;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.iam.domain.repository.UserRoleRepository;
import com.nexora.iam.domain.service.PasswordEncoder;
import com.nexora.iam.infrastructure.BuiltInRoleProvisioner;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需要登录态的 HTTP 集成测试基类。
 *
 * <p>权限拦截开启后（{@code nexora.iam.authentication-required} 与
 * {@code nexora.iam.permission-enforcement-enabled} 默认 true），直接调接口会先被
 * {@code AuthenticationInterceptor} 拦下（401）。本类为子类准备一个<strong>真实的已登录会话</strong>：
 * <ol>
 *   <li>为该测试租户补齐内置角色（真实流程由 {@code TenantCreatedEvent} 触发，
 *       而测试租户不是通过租户接口创建的，故显式补一次）；</li>
 *   <li>建一个账号，授予<strong>指定的内置角色</strong>——角色按用例场景挑选，
 *       不给「全权限用户」，否则等于把拦截换成了另一种形式的关闭；</li>
 *   <li>走真实登录接口 {@code POST /api/v1/iam/auth/login} 取令牌，而不是伪造会话——
 *       否则登录链路本身（含租户解析、账号状态校验）就没被覆盖。</li>
 * </ol>
 *
 * <p>授权刻意走仓储而不是 {@code RoleAssignmentCommandService}：后者的授权上限校验
 * 以「操作人的有效权限」为基准，而操作人正是本类刚建出来的测试账号，
 * 会形成「要先有权限才能授权」的死循环。测试夹具直接落分配，绕开的是夹具，
 * 不是被测的拦截逻辑。
 *
 * <p>{@link #perform} 自动带上会话令牌，因此子类只需把 {@code mockMvc.perform}
 * 换成 {@code perform}；需要以别的身份或未登录身份调用时，仍用
 * {@code mockMvc.perform}（登录接口、401 断言等）。
 */
@AutoConfigureMockMvc
@Transactional
public abstract class AuthenticatedApiIntegrationTest extends AbstractIntegrationTest {

    /** 集成测试账号统一密码（满足长度 ≥ 12 且非纯数字/字母）。 */
    protected static final String TEST_PASSWORD = "Nexora@Test2026";

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Autowired
    private BuiltInRoleProvisioner builtInRoleProvisioner;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private SaTokenDao saTokenDao;

    /** 当前会话令牌，由 {@link #建立已登录会话} 写入。 */
    private String token;

    /**
     * 当前会话<strong>用户</strong>的标识。
     *
     * <p>⚠️ 会话用户是每次 {@link #建立已登录会话} <strong>新建</strong>的
     * （用户名 {@code it<uuid>}），而 {@code GET /iam/auth/me} <strong>不返回 id</strong> ——
     * 因此需要「给自己发一条通知 / 读自己的数据」的用例<strong>拿不到自己的 id</strong>。
     * 信息在创建时就存在，暴露它是顺手的。
     *
     * <p>⚠️ {@link #建立额外会话} <strong>不</strong>改它（那个会话有自己的身份）。
     */
    protected long currentUserId;

    /** 令牌请求头名，取自登录响应的 {@code tokenName}，避免与配置脱节。 */
    private String tokenHeader = "nexora-token";

    /**
     * 把 Sa-Token 的会话存储重新绑定到<strong>当前上下文</strong>的实现。
     *
     * <p>{@code SaManager} 是 JVM 级全局，而 Spring 测试会在同一 JVM 里为不同配置
     * （是否 {@code @AutoConfigureMockMvc}、是否 {@code webEnvironment = NONE}）
     * 建立并<strong>先后停止</strong>多个 {@code ApplicationContext}。上下文停止后，
     * 它的 {@code LettuceConnectionFactory} 进入 STOPPED 状态，而 {@code SaManager}
     * 仍可能指向那个上下文的 {@code SaTokenDao}——于是登录（写会话）与鉴权（读会话）
     * 抛 {@code IllegalStateException: LettuceConnectionFactory has been STOPPED}，
     * 表现为 500 而不是断言失败，很难定位。
     *
     * <p>生产环境只有一个上下文，不存在这个问题；这是纯测试夹具层面的适配，
     * 不改变任何被测行为——会话仍然真实写入 Redis。
     */
    @BeforeEach
    void 绑定当前上下文的会话存储() {
        SaManager.setSaTokenDao(saTokenDao);
    }

    /**
     * 为指定租户建立一个持有某内置角色的已登录会话。
     *
     * @param tenantId         测试租户标识
     * @param builtInRoleCode  内置角色编码，如 {@code TENANT_OWNER} / {@code PLATFORM_ADMIN}
     * @return 会话令牌
     * @throws Exception 登录失败
     */
    protected String 建立已登录会话(long tenantId, String builtInRoleCode) throws Exception {
        Role role = 确保内置角色(tenantId, builtInRoleCode);
        String username = "it" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        User user = User.create(
                tenantId,
                Username.of(username),
                DisplayName.of("集成测试账号"),
                passwordEncoder.encode(TEST_PASSWORD),
                Email.ofNullable(null),
                Phone.ofNullable(null),
                "integration-test");
        userRepository.save(user);

        long scopeId = role.getScope() == RoleScope.PLATFORM ? Role.PLATFORM_TENANT_ID : tenantId;
        userRoleRepository.save(UserRole.grant(
                tenantId,
                user.getId(),
                role.getId(),
                role.getScope(),
                scopeId,
                DataScopeType.ALL,
                null,
                "integration-test"));

        token = 登录(tenantId, username);
        currentUserId = user.getId();
        return token;
    }

    /**
     * 建立一个额外的已登录会话，<strong>不改变</strong> {@link #perform} 使用的默认令牌。
     *
     * <p>用于同一用例内需要第二个身份的场景（如「租户 B 查不到租户 A 的数据」）。
     *
     * @param tenantId        目标租户标识
     * @param builtInRoleCode 内置角色编码
     * @return 该会话的令牌
     * @throws Exception 登录失败
     */
    protected String 建立额外会话(long tenantId, String builtInRoleCode) throws Exception {
        String previousToken = token;
        try {
            return 建立已登录会话(tenantId, builtInRoleCode);
        } finally {
            token = previousToken;
        }
    }

    /**
     * 以当前会话发起请求。
     *
     * @param builder 请求构造器
     * @return 结果动作
     * @throws Exception 请求失败
     */
    protected ResultActions perform(MockHttpServletRequestBuilder builder) throws Exception {
        return mockMvc.perform(builder.header(tokenHeader, token));
    }

    /**
     * 以当前会话发起 <strong>multipart</strong> 请求（文件上传）。
     *
     * <p>⚠️ 必须有这个重载：{@code MockMultipartHttpServletRequestBuilder}
     * <strong>不是</strong> {@code MockHttpServletRequestBuilder} 的子类
     * （Spring 6 起 multipart 的构造器自成一支），因此上方的重载接不住它 ——
     * 而测试里又不能直接写 {@code mockMvc.perform(...)}，因为令牌是私有的。
     *
     * @param builder multipart 请求构造器
     * @return 结果动作
     * @throws Exception 请求失败
     */
    protected ResultActions perform(MockMultipartHttpServletRequestBuilder builder)
            throws Exception {
        return mockMvc.perform(builder.header(tokenHeader, token));
    }

    /**
     * 以指定令牌发起请求，用于同一用例内的多身份场景（如跨租户隔离）。
     *
     * @param otherToken 另一会话的令牌
     * @param builder    请求构造器
     * @return 结果动作
     * @throws Exception 请求失败
     */
    protected ResultActions performAs(String otherToken, MockHttpServletRequestBuilder builder)
            throws Exception {
        return mockMvc.perform(builder.header(tokenHeader, otherToken));
    }

    /**
     * 清除当前会话令牌，用于断言未登录行为。
     */
    protected void 清除会话() {
        token = null;
    }

    private Role 确保内置角色(long tenantId, String builtInRoleCode) {
        builtInRoleProvisioner.ensureForTenant(tenantId);
        return roleRepository
                .findByCode(tenantId, RoleCode.of(builtInRoleCode))
                .orElseThrow(() -> new IllegalStateException(
                        "内置角色未初始化：" + builtInRoleCode + "，租户 " + tenantId));
    }

    /**
     * 走真实登录接口取令牌。
     *
     * <p>登录期租户由 {@code TenantContext} / {@code X-Tenant-Id} 解析（O-1），
     * 这里临时绑定目标租户，避免子类 {@code @BeforeEach} 的执行顺序影响结果。
     */
    private String 登录(long tenantId, String username) throws Exception {
        String body =
                """
                {"username":"%s","password":"%s"}
                """.formatted(username, TEST_PASSWORD);

        String previousTenant = TenantContext.get();
        TenantContext.set(String.valueOf(tenantId));
        String json;
        try {
            json = mockMvc.perform(post("/api/v1/iam/auth/login")
                            .header("X-Tenant-Id", String.valueOf(tenantId))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
        } finally {
            if (previousTenant == null) {
                TenantContext.clear();
            } else {
                TenantContext.set(previousTenant);
            }
        }

        tokenHeader = JsonPath.read(json, "$.data.tokenName");
        return JsonPath.read(json, "$.data.token");
    }
}
