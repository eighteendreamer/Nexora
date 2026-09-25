package com.nexora.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.core.tenant.TenantContext;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 平台级「在指定租户内建账号」集成测试——{@code docs/OPEN-DECISIONS.md} O-21 方案 A。
 *
 * <p><strong>本类覆盖的是 O-21 里那条从未被覆盖的路径</strong>：平台管理员能建租户，
 * 却建不了该租户的第一个账号（{@code PLATFORM_ADMIN} 的作用域是租户 0，
 * 换到别的租户上下文后一条角色都解析不出来 → 403）。因此租户建得出来、永远用不了。
 * 其它集成测试都用「直接落库授角色」绕过了这一段，缺陷才能长期存在。
 *
 * <p>第一条用例刻意走<strong>完整链路</strong>：平台管理员建租户 → 用平台级接口在该租户
 * 建 owner 账号并授予 {@code TENANT_OWNER} → <strong>用该账号真实登录</strong> →
 * 在该租户上下文里调需要租户权限的接口（{@code GET /api/v1/iam/users}）。
 * 修复前这一步恒为 403。
 *
 * <p><strong>调用上下文</strong>：平台级接口以平台租户（{@code 0}）为上下文
 * （{@code X-Tenant-Id} 或测试线程上的 {@code TenantContext}），目标租户走路径——
 * 与 M05 的 {@code /audit/platform/logs} 同一约定。若以目标租户为上下文，
 * {@code PLATFORM_ADMIN} 的权限点根本解析不出来，这一点本身就是 O-21 的根因。
 *
 * <p>继承 {@link AuthenticatedApiIntegrationTest} 复用其真实登录夹具与会话存储重绑定；
 * 类级 {@code @Transactional} 让用例数据随回滚消失。唯一的例外是审计：
 * {@code AuditCommandService} 刻意用 {@code REQUIRES_NEW} 独立事务写入（审计不能随业务回滚），
 * 因此它<strong>会真的落库</strong>，由 {@link #清理审计()} 以独立事务删除。
 */
class PlatformTenantUserProvisioningIntegrationTest extends AuthenticatedApiIntegrationTest {

    /** 平台保留租户：平台管理员账号与平台级权限点都归属此处。 */
    private static final long PLATFORM_TENANT_ID = 0L;

    /** 一个普通租户，用于「非平台管理员」的权限边界断言。 */
    private static final long OTHER_TENANT_ID = 9_300_101L;

    /** 本功能写入的审计动作名，与生产代码保持一致。 */
    private static final String AUDIT_ACTION = "iam.platform.user.provision";

    /** 目标租户不存在时使用的标识。 */
    private static final long MISSING_TENANT_ID = 999_999_999L;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void 建立平台管理员会话() throws Exception {
        TenantContext.set(String.valueOf(PLATFORM_TENANT_ID));
        建立已登录会话(PLATFORM_TENANT_ID, "PLATFORM_ADMIN");
    }

    @AfterEach
    void 清理租户上下文() {
        TenantContext.clear();
    }

    /**
     * 清理本功能留下的审计记录。
     *
     * <p>必须用 {@code REQUIRES_NEW}：类级 {@code @Transactional} 的回滚覆盖不到
     * 审计——它是独立事务写进去的。普通删除会跟着测试事务一起回滚，等于没清。
     */
    @AfterEach
    void 清理审计() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        template.executeWithoutResult(
                status -> jdbcTemplate.update(
                        "DELETE FROM audit.audit_log WHERE action = ?", AUDIT_ACTION));
    }

    // ------------------------------------------------------------ 核心验收

    @Test
    @DisplayName("完整开通链路：建租户 → 建 owner 账号并授 TENANT_OWNER → 登录 → 租户内接口非 403")
    void 完整开通链路走通() throws Exception {
        long tenantId = 创建租户();
        String username = 唯一登录名();

        平台建号(tenantId, username, List.of("TENANT_OWNER"), true)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.data.username").value(username))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));

        // 用刚建出来的账号在<strong>该租户</strong>上下文里真实登录
        String loginJson = 登录(tenantId, username);
        assertThat(读字符串列表(loginJson, "$.data.roles"))
                .as("平台级接口必须真的把 TENANT_OWNER 授予了该账号，否则租户仍不可用")
                .contains("TENANT_OWNER");
        assertThat(读字符串列表(loginJson, "$.data.permissions")).contains("iam:user:view");

        // 关键断言：修复前这里恒为 403（owner 在该租户内没有任何角色）
        String ownerToken = JsonPath.read(loginJson, "$.data.token");
        performAs(ownerToken, get("/api/v1/iam/users")
                        .header("X-Tenant-Id", String.valueOf(tenantId))
                        .param("page", "1")
                        .param("pageSize", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].username").value(username));
    }

    @Test
    @DisplayName("跨租户建号写入高危审计，可在平台级审计查询里查到")
    void 跨租户建号留高危审计() throws Exception {
        long tenantId = 创建租户();
        String username = 唯一登录名();

        平台建号(tenantId, username, List.of("TENANT_OWNER"), true)
                .andExpect(status().isCreated());

        String json = perform(get("/api/v1/audit/platform/logs")
                        .param("tenantId", String.valueOf(PLATFORM_TENANT_ID))
                        .param("action", AUDIT_ACTION)
                        .param("from", Instant.now().minus(1, ChronoUnit.HOURS).toString())
                        .param("to", Instant.now().plus(1, ChronoUnit.HOURS).toString()))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(((Number) JsonPath.read(json, "$.data.total")).longValue())
                .as("跨租户建账号必须留下审计")
                .isGreaterThanOrEqualTo(1L);
        assertThat((Boolean) JsonPath.read(json, "$.data.records[0].highRisk"))
                .as("跨租户建账号属高危操作，审计必须标记为高危")
                .isTrue();
        assertThat((String) JsonPath.read(json, "$.data.records[0].detail")).contains(username);
    }

    // ------------------------------------------------------------ 权限边界

    @Test
    @DisplayName("非平台管理员调用平台级建号接口返回 403")
    void 非平台管理员被拒绝() throws Exception {
        // 目标租户的租户所有者：它在自己租户内权限齐全，但不持有平台级权限点
        TenantContext.set(String.valueOf(OTHER_TENANT_ID));
        String tenantOwnerToken = 建立额外会话(OTHER_TENANT_ID, "TENANT_OWNER");

        performAs(tenantOwnerToken, post("/api/v1/iam/platform/tenants/" + OTHER_TENANT_ID + "/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(建号请求体(唯一登录名(), List.of("TENANT_OWNER"), true)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("平台级建号只能授予租户级角色，授予平台级角色被拒绝")
    void 平台级角色不可跨租户授予() throws Exception {
        long tenantId = 创建租户();

        // 平台管理员虽然持有 PLATFORM_ADMIN，但不能借这条接口把它授到别的租户里：
        // 那会让「平台级角色只属于平台租户」这条不变式失效。
        平台建号(tenantId, 唯一登录名(), List.of("PLATFORM_ADMIN"), true)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IAM_ROLE_SCOPE_VIOLATION"));
    }

    @Test
    @DisplayName("授予目标租户内不存在的角色被拒绝")
    void 不存在的角色被拒绝() throws Exception {
        long tenantId = 创建租户();

        平台建号(tenantId, 唯一登录名(), List.of("NO_SUCH_ROLE"), true)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("IAM_ROLE_NOT_FOUND"));
    }

    // ------------------------------------------------------------ 参数与目标校验

    @Test
    @DisplayName("目标租户不存在时显式报错，而不是建出孤儿账号")
    void 目标租户不存在显式报错() throws Exception {
        平台建号(MISSING_TENANT_ID, 唯一登录名(), List.of("TENANT_OWNER"), true)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("IAM_TARGET_TENANT_NOT_FOUND"));
    }

    @Test
    @DisplayName("未二次确认的跨租户建号被拒绝")
    void 未二次确认被拒绝() throws Exception {
        long tenantId = 创建租户();

        平台建号(tenantId, 唯一登录名(), List.of("TENANT_OWNER"), false)
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
    }

    @Test
    @DisplayName("不授予任何角色也能建号（角色列表可空）")
    void 角色列表可空() throws Exception {
        long tenantId = 创建租户();

        平台建号(tenantId, 唯一登录名(), null, true)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("SUCCESS"));
    }

    // ------------------------------------------------------------ 夹具

    private static String 唯一登录名() {
        return "po" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private static String 建号请求体(String username, List<String> roleCodes, boolean confirmed) {
        String roles = roleCodes == null
                ? "null"
                : "[" + String.join(",", roleCodes.stream().map(code -> "\"" + code + "\"").toList())
                        + "]";
        return """
                {"username":"%s","displayName":"租户所有者","password":"%s","roleCodes":%s,"confirmed":%s}
                """
                .formatted(username, TEST_PASSWORD, roles, confirmed);
    }

    /**
     * 平台管理员在平台租户上下文里创建目标租户。
     *
     * <p>{@code ownerUserId} 只能是占位值：账号尚不存在，这正是 O-21 的死锁本身。
     * 事件订阅方找不到该账号会跳过自动分配，由本用例后续显式补齐。
     */
    private long 创建租户() throws Exception {
        String code = "o21-" + UUID.randomUUID().toString().substring(0, 8);
        String body = """
                {"code":"%s","name":"O-21 开通链路租户","ownerUserId":"pending-owner"}
                """.formatted(code);
        String json = perform(post("/api/v1/tenants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return ((Number) JsonPath.read(json, "$.data.id")).longValue();
    }

    private ResultActions 平台建号(
            long tenantId, String username, List<String> roleCodes, boolean confirmed)
            throws Exception {
        return perform(post("/api/v1/iam/platform/tenants/" + tenantId + "/users")
                .contentType(MediaType.APPLICATION_JSON)
                .content(建号请求体(username, roleCodes, confirmed)));
    }

    /** 走真实登录接口，在指定租户上下文里取会话。 */
    private String 登录(long tenantId, String username) throws Exception {
        String body = """
                {"username":"%s","password":"%s"}
                """.formatted(username, TEST_PASSWORD);
        return mockMvc.perform(post("/api/v1/iam/auth/login")
                        .header("X-Tenant-Id", String.valueOf(tenantId))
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
}
