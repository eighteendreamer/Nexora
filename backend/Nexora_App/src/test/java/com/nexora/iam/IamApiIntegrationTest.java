package com.nexora.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.core.tenant.TenantContext;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * IAM 模块 HTTP 接口集成测试。
 *
 * <p>对应 {@code 09-test-plan.md} §3.5。重点是三条**安全断言**：
 * 响应不含密码散列、登录失败不泄露账号是否存在、高危操作必须二次确认。
 *
 * <p>租户上下文通过 {@link TenantContext} 显式设置，模拟登录后的真实调用链，
 * 而不是让接口从请求体自报租户。
 *
 * <p><strong>登录态</strong>：用户与角色管理是<strong>租户所有者</strong>的职责，
 * 用例以内置角色 {@code TENANT_OWNER} 的账号发起请求（覆盖 {@code iam:user:*}
 * 与 {@code iam:role:*}）；登录接口本身无需会话，仍直接调 {@code mockMvc.perform}。
 */
class IamApiIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT_ID = 9_300_001L;
    private static final long OTHER_TENANT_ID = 9_300_002L;
    private static final String PASSWORD = "Nexora@Test2026";

    @BeforeEach
    void 建立租户所有者会话() throws Exception {
        TenantContext.set(String.valueOf(TENANT_ID));
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
    }

    @AfterEach
    void 清理租户上下文() {
        TenantContext.clear();
    }

    private String uniqueUsername() {
        return "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private long createUser(String username) throws Exception {
        String body =
                """
                {"username":"%s","displayName":"测试用户","password":"%s"}
                """
                        .formatted(username, PASSWORD);
        String json =
                perform(
                                post("/api/v1/iam/users")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(body))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return ((Number) JsonPath.read(json, "$.data.id")).longValue();
    }

    private long createRole() throws Exception {
        String code = "R" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        String body =
                """
                {"code":"%s","name":"菜单迁移测试角色","scope":"TENANT"}
                """
                        .formatted(code);
        String json =
                perform(
                                post("/api/v1/iam/roles")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(body))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return ((Number) JsonPath.read(json, "$.data.id")).longValue();
    }

    @Test
    @DisplayName("创建用户返回统一响应体且不含密码散列")
    void 创建用户不含密码散列() throws Exception {
        String username = uniqueUsername();
        String body =
                """
                {"username":"%s","displayName":"张三","password":"%s","email":"z@acme.com"}
                """
                        .formatted(username, PASSWORD);

        String json =
                perform(
                                post("/api/v1/iam/users")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(body))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.code").value("SUCCESS"))
                        .andExpect(jsonPath("$.data.username").value(username))
                        .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        // 安全断言：整个响应体不得出现密码或散列
        assertThat(json).doesNotContain(PASSWORD);
        assertThat(json).doesNotContain("password");
        assertThat(json).doesNotContain("$2a$");
    }

    @Test
    @DisplayName("用户列表返回分页结构且不含密码散列")
    void 用户列表不含密码散列() throws Exception {
        createUser(uniqueUsername());

        String json =
                perform(get("/api/v1/iam/users").param("page", "1").param("pageSize", "20"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.records").isArray())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        assertThat(json).doesNotContain("$2a$");
        assertThat(json).doesNotContain("password");
    }

    @Test
    @DisplayName("登录密码错误返回统一 401，不区分账号是否存在")
    void 登录密码错误不泄露账号存在性() throws Exception {
        String username = uniqueUsername();
        createUser(username);

        String wrongPassword =
                """
                {"username":"%s","password":"WrongPassword@2026"}
                """
                        .formatted(username);
        mockMvc.perform(
                        post("/api/v1/iam/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(wrongPassword))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("IAM_INVALID_CREDENTIALS"));

        // 不存在的账号必须返回完全相同的错误码，否则可被用来枚举账号
        String unknownUser =
                """
                {"username":"nobody_%s","password":"WrongPassword@2026"}
                """
                        .formatted(UUID.randomUUID().toString().substring(0, 8));
        mockMvc.perform(
                        post("/api/v1/iam/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(unknownUser))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("IAM_INVALID_CREDENTIALS"));
    }

    @Test
    @DisplayName("登录成功返回令牌与权限，且不含密码散列")
    void 登录成功返回令牌() throws Exception {
        String username = uniqueUsername();
        createUser(username);

        String body =
                """
                {"username":"%s","password":"%s"}
                """
                        .formatted(username, PASSWORD);

        String json =
                mockMvc.perform(
                                post("/api/v1/iam/auth/login")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(body))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.token").isNotEmpty())
                        .andExpect(jsonPath("$.data.user.username").value(username))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        assertThat(json).doesNotContain(PASSWORD);
        assertThat(json).doesNotContain("$2a$");
    }

    @Test
    @DisplayName("重置他人密码未二次确认返回 CONFIRMATION_REQUIRED")
    void 重置密码需二次确认() throws Exception {
        long userId = createUser(uniqueUsername());

        String body =
                """
                {"newPassword":"Another@Test2026","confirmed":false}
                """;
        perform(
                        post("/api/v1/iam/users/" + userId + "/reset-password")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
    }

    @Test
    @DisplayName("禁用用户未二次确认返回 CONFIRMATION_REQUIRED")
    void 禁用用户需二次确认() throws Exception {
        long userId = createUser(uniqueUsername());

        String body =
                """
                {"reason":"离职","confirmed":false}
                """;
        perform(
                        post("/api/v1/iam/users/" + userId + "/disable")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
    }

    @Test
    @DisplayName("O-31 回归：删除角色漏传 confirmed 走查询参数默认未确认，返回 428")
    void 删除角色漏传二次确认返回428() throws Exception {
        long roleId = createRole();

        // 删除角色是查询参数式高危接口（契约 §1.8：?confirmed=true）。
        // 漏传时 @RequestParam 默认 false，应用层把它当「未确认」→ 428，
        // 而不是 400 或 500。
        perform(delete("/api/v1/iam/roles/" + roleId))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
    }

    @Test
    @DisplayName("O-31 核实：请求体式高危接口漏传 confirmed 由 @NotNull 拦为 400（契约 §1.2 明文要求）")
    void 禁用用户漏传二次确认返回400() throws Exception {
        long userId = createUser(uniqueUsername());

        // 契约 §1.2「布尔字段一律用装箱类型 + @NotNull，避免漏传被静默当作 false」：
        // 请求体式接口的 confirmed 是必填字段，漏传在校验层被拦为 400 VALIDATION_ERROR，
        // 不会到达应用层。这是**契约规定的**行为（与查询参数式的 428 并存），
        // 此处钉住现状，避免被误当作 O-31 的同类缺陷而改错。
        perform(
                        post("/api/v1/iam/users/" + userId + "/disable")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"reason":"离职"}
                                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("跨租户隔离：租户 B 查不到租户 A 的用户")
    void 跨租户隔离() throws Exception {
        String username = uniqueUsername();
        createUser(username);

        // 用「租户 B 的会话」查询，而不是给同一会话改租户上下文：
        // 权限判定按会话所属租户展开，改上下文会让判定直接落到「无角色」，
        // 那样测出来的是 403，而不是数据隔离本身
        String tenantBToken = 建立额外会话(OTHER_TENANT_ID, "TENANT_OWNER");
        TenantContext.set(String.valueOf(OTHER_TENANT_ID));
        try {
            performAs(tenantBToken, get("/api/v1/iam/users")
                            .param("keyword", username)
                            .param("page", "1")
                            .param("pageSize", "20"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(0))
                    .andExpect(jsonPath("$.data.records").isEmpty());
        } finally {
            TenantContext.set(String.valueOf(TENANT_ID));
        }
    }

    @Test
    @DisplayName("登录名在租户内唯一，重复创建返回 409")
    void 登录名租户内唯一() throws Exception {
        String username = uniqueUsername();
        createUser(username);

        String body =
                """
                {"username":"%s","displayName":"重复","password":"%s"}
                """
                        .formatted(username, PASSWORD);
        perform(
                        post("/api/v1/iam/users")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IAM_USERNAME_DUPLICATED"));
    }

    @Test
    @DisplayName("角色菜单按编码全量替换，菜单重建不影响已有配置")
    void 角色菜单按编码全量替换() throws Exception {
        long roleId = createRole();

        // 菜单编码取自 M04 的菜单目录（启动时已幂等补齐）
        String menus =
                """
                {"menuCodes":["system","system:menus"]}
                """;
        perform(
                        put("/api/v1/iam/roles/" + roleId + "/menus")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(menus))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"));

        // 回读：提交的是编码，读出来也必须是编码——不是菜单标识
        perform(get("/api/v1/iam/roles/" + roleId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.menuCodes.length()").value(2))
                .andExpect(jsonPath("$.data.menuCodes[0]").value("system"))
                .andExpect(jsonPath("$.data.menuCodes[1]").value("system:menus"));

        // 全量替换语义：提交空集合即清空
        perform(
                        put("/api/v1/iam/roles/" + roleId + "/menus")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"menuCodes\":[]}"))
                .andExpect(status().isOk());
        perform(get("/api/v1/iam/roles/" + roleId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.menuCodes").isEmpty());
    }

    @Test
    @DisplayName("提交不存在的菜单编码返回 IAM_MENU_NOT_FOUND")
    void 不存在的菜单编码被拒绝() throws Exception {
        long roleId = createRole();

        perform(
                        put("/api/v1/iam/roles/" + roleId + "/menus")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"menuCodes\":[\"no-such-menu\"]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("IAM_MENU_NOT_FOUND"));
    }

    @Test
    @DisplayName("登录名格式非法返回参数校验错误")
    void 登录名格式非法() throws Exception {
        String body =
                """
                {"username":"1bad","displayName":"非法","password":"%s"}
                """
                        .formatted(PASSWORD);
        perform(
                        post("/api/v1/iam/users")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
