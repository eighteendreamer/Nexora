package com.nexora.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nexora.AbstractIntegrationTest;
import com.nexora.core.tenant.TenantContext;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * IAM 模块 HTTP 接口集成测试。
 *
 * <p>对应 {@code 09-test-plan.md} §3.5。重点是三条**安全断言**：
 * 响应不含密码散列、登录失败不泄露账号是否存在、高危操作必须二次确认。
 *
 * <p>租户上下文通过 {@link TenantContext} 显式设置，模拟登录后的真实调用链，
 * 而不是让接口从请求体自报租户。
 */
@AutoConfigureMockMvc
@Transactional
class IamApiIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT_ID = 9_300_001L;
    private static final long OTHER_TENANT_ID = 9_300_002L;
    private static final String PASSWORD = "Nexora@Test2026";

    @Autowired
    private MockMvc mockMvc;

    @BeforeEach
    void 设置租户上下文() {
        TenantContext.set(String.valueOf(TENANT_ID));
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
                mockMvc.perform(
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
                mockMvc.perform(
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
                mockMvc.perform(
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
                mockMvc.perform(get("/api/v1/iam/users").param("page", "1").param("pageSize", "20"))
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
        mockMvc.perform(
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
        mockMvc.perform(
                        post("/api/v1/iam/users/" + userId + "/disable")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
    }

    @Test
    @DisplayName("跨租户隔离：租户 B 查不到租户 A 的用户")
    void 跨租户隔离() throws Exception {
        String username = uniqueUsername();
        createUser(username);

        TenantContext.set(String.valueOf(OTHER_TENANT_ID));
        mockMvc.perform(
                        get("/api/v1/iam/users")
                                .param("keyword", username)
                                .param("page", "1")
                                .param("pageSize", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.records").isEmpty());

        TenantContext.set(String.valueOf(TENANT_ID));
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
        mockMvc.perform(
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
        mockMvc.perform(
                        put("/api/v1/iam/roles/" + roleId + "/menus")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(menus))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"));

        // 回读：提交的是编码，读出来也必须是编码——不是菜单标识
        mockMvc.perform(get("/api/v1/iam/roles/" + roleId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.menuCodes.length()").value(2))
                .andExpect(jsonPath("$.data.menuCodes[0]").value("system"))
                .andExpect(jsonPath("$.data.menuCodes[1]").value("system:menus"));

        // 全量替换语义：提交空集合即清空
        mockMvc.perform(
                        put("/api/v1/iam/roles/" + roleId + "/menus")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"menuCodes\":[]}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/iam/roles/" + roleId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.menuCodes").isEmpty());
    }

    @Test
    @DisplayName("提交不存在的菜单编码返回 IAM_MENU_NOT_FOUND")
    void 不存在的菜单编码被拒绝() throws Exception {
        long roleId = createRole();

        mockMvc.perform(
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
        mockMvc.perform(
                        post("/api/v1/iam/users")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
