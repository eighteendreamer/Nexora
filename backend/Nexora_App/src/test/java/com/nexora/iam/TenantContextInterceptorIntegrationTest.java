package com.nexora.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.core.tenant.TenantContext;
import com.nexora.iam.infrastructure.TenantContextInterceptor;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 租户上下文的<strong>HTTP 端到端</strong>与清理验证（{@code docs/OPEN-DECISIONS.md} O-18）。
 *
 * <p><strong>本类为什么必须存在</strong>：O-18 的根因不是「租户逻辑写错了」，而是
 * 「没有任何组件把请求头里的租户写进 {@code TenantContext}」——
 * 663 个既有测试全部直接调服务层并显式传 {@code tenantId}，
 * <strong>没有一个走 HTTP 并断言租户上下文被建立</strong>，于是「逻辑对、接线断」被完整漏过。
 * 因此这里刻意只走 HTTP，且<strong>不</strong>手工设置 {@code TenantContext}：
 * 一旦手工设置，断言就退化成「自己给自己发通行证」，与既有测试犯同一个错。
 *
 * <p>覆盖四件事：
 * <ol>
 *   <li>带 token + {@code X-Tenant-Id} 调需要租户的接口<strong>不再</strong>返回
 *       {@code TENANT_REQUIRED}（O-18 的原始故障）；</li>
 *   <li>请求结束即清理——同一线程处理完租户 A 的请求后，租户 B 的请求看不到 A 的上下文
 *       （串租户不会报错，比接口不可用严重得多）；</li>
 *   <li>缺请求头不抛异常，不需要租户的接口照常可用；</li>
 *   <li>请求头格式非法返回 {@code TENANT_REQUIRED}，且不留下半写入的上下文。</li>
 * </ol>
 */
class TenantContextInterceptorIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT_ID = 9_700_001L;
    private static final long OTHER_TENANT_ID = 9_700_002L;

    // 刻意不在 @BeforeEach 里 TenantContext.set(...)：租户的唯一来源必须是请求头。

    /** 给请求带上租户请求头。 */
    private static MockHttpServletRequestBuilder 带租户(
            long tenantId, MockHttpServletRequestBuilder builder) {
        return builder.header(TenantContextInterceptor.TENANT_HEADER, String.valueOf(tenantId));
    }

    private String 创建用户(long tenantId, String username) throws Exception {
        String body =
                """
                {"username":"%s","displayName":"租户上下文测试","password":"%s"}
                """.formatted(username, TEST_PASSWORD);
        return perform(带租户(tenantId, post("/api/v1/iam/users"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private static String 唯一登录名() {
        return "tc" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    @Test
    @DisplayName("带 token 与 X-Tenant-Id 调需要租户的接口：不再返回 TENANT_REQUIRED")
    void 请求头租户写入上下文后接口可用() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");

        // 前置断言：上下文为空。若这里不为空，说明租户是从别处来的，本用例就失去意义
        assertThat(TenantContext.get()).isNull();

        // O-18 表格里的接口：修复前恒为 400 TENANT_REQUIRED（权限判定先于控制器执行）
        perform(带租户(TENANT_ID, get("/api/v1/iam/users"))
                        .param("page", "1")
                        .param("pageSize", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"));

        // 另一个模块的接口：控制器直接读 TenantContext.requireId()，
        // 证明上下文确实由拦截器建立，而不是被 IAM 的控制器顺手补上
        perform(带租户(TENANT_ID, get("/api/v1/system/configs")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"));
    }

    @Test
    @DisplayName("缺请求头但会话有租户：接口仍可用（O-1 之后租户以会话为准）")
    void 缺请求头时会话提供租户() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");

        // O-1 之前这里期望 400 TENANT_REQUIRED（租户只认请求头）。
        // 改为会话推导后，已登录会话本身就带租户，因此请求头缺失不再导致失败
        // ——这正是前端「不再维护租户头」的依据。
        perform(get("/api/v1/iam/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"));

        // 但登录接口仍需租户：此刻还没有会话，租户只能来自请求头。
        // 报的是干净的 TENANT_REQUIRED，而不是「无租户导致 500」或「用租户 0 登录成功」。
        mockMvc.perform(post("/api/v1/iam/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"nobody-here","password":"WrongPassword@2026"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANT_REQUIRED"));
    }

    @Test
    @DisplayName("缺请求头不抛异常：存活探针等不需要租户的接口照常可用")
    void 缺请求头不影响不需要租户的接口() throws Exception {
        // 存活探针刻意不带请求头：它本来就与租户无关，若拦截器在这里抛错，系统会直接不可用
        mockMvc.perform(get("/api/v1/platform/ping"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("pong"));
    }

    @Test
    @DisplayName("请求头格式非法返回 TENANT_REQUIRED，且不留下半写入的上下文")
    void 请求头格式非法被拒绝() throws Exception {
        mockMvc.perform(get("/api/v1/platform/ping")
                        .header(TenantContextInterceptor.TENANT_HEADER, "not-a-number"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANT_REQUIRED"));

        // 抛错发生在写入之前，因此线程上不会残留一个「非法但非空」的租户
        assertThat(TenantContext.get()).isNull();
    }

    @Test
    @DisplayName("清理：同一线程连续处理两个租户的请求，第二个看不到第一个的租户")
    void 请求结束不残留租户() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
        String username = 唯一登录名();
        创建用户(TENANT_ID, username);

        // 1) 租户 A 自己能看到这条数据
        perform(带租户(TENANT_ID, get("/api/v1/iam/users"))
                        .param("keyword", username)
                        .param("page", "1")
                        .param("pageSize", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        // 2) 请求一结束就清理：线程上没有残留。Tomcat 的工作线程会被复用，
        //    残留的租户会被下一个请求读到——那是跨租户数据泄露，且不报错
        assertThat(TenantContext.get()).isNull();

        // 3) 换成租户 B 的会话：拿到的是 B 的上下文，而不是上一步残留的 A。
        //    若残留，这里会以「B 的用户在 A 租户下没有角色」变成 403，而不是 total = 0
        String otherToken = 建立额外会话(OTHER_TENANT_ID, "TENANT_OWNER");
        performAs(otherToken, 带租户(OTHER_TENANT_ID, get("/api/v1/iam/users"))
                        .param("keyword", username)
                        .param("page", "1")
                        .param("pageSize", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.records").isEmpty());

        // 4) 换成不带租户头的请求时不得「用错租户」：会话是 B，因此仍以 B 的身份查询。
        //    若前面残留了租户 A 且会话未生效，这一步会查到 A 的数据（total = 1）而不是 0。
        performAs(otherToken, get("/api/v1/iam/users")
                        .param("keyword", username)
                        .param("page", "1")
                        .param("pageSize", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
    }
}
