package com.nexora.iam;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.core.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * 权限拦截的<strong>存在性</strong>验证。
 *
 * <p>其它集成测试只证明「有权限的用户能调通」——那在拦截被关掉时同样会通过，
 * 无法区分「拦截生效」与「根本没拦」。本类专门证明拦截真的在拦：
 * <ol>
 *   <li>未登录 → 401（登录态校验，第一步）；</li>
 *   <li>白名单（登录、存活探针）未登录仍可访问，否则系统不可用；</li>
 *   <li>已登录但缺权限点 → 403（权限点校验，第二步）；</li>
 *   <li>权限点粒度有效：同一账号能查用户、却没有重置密码权限。</li>
 * </ol>
 *
 * <p>第 3、4 条刻意使用<strong>低权限内置角色</strong>（{@code TENANT_MEMBER} 无任何权限点、
 * {@code TENANT_ADMIN} 无 {@code iam:user:reset-password}），而不是给测试账号配「全权限」——
 * 后者会让拦截形同虚设，测不出任何东西。
 */
class PermissionEnforcementIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT_ID = 9_400_001L;

    @BeforeEach
    void 设置租户上下文() {
        TenantContext.set(String.valueOf(TENANT_ID));
    }

    @AfterEach
    void 清理租户上下文() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("未登录访问受保护接口返回 401")
    void 未登录返回401() throws Exception {
        // 刻意用 mockMvc 直调：perform 会带上会话，这里要的正是「没有会话」
        mockMvc.perform(get("/api/v1/iam/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("白名单接口未登录可访问：存活探针与登录接口")
    void 白名单未登录可访问() throws Exception {
        mockMvc.perform(get("/api/v1/platform/ping"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("pong"));

        // 登录接口若被拦，用户永远拿不到会话。返回凭据错误而不是未登录，说明它确实可达
        mockMvc.perform(post("/api/v1/iam/auth/login")
                        .header("X-Tenant-Id", String.valueOf(TENANT_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"nobody-here","password":"WrongPassword@2026"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("IAM_INVALID_CREDENTIALS"));
    }

    @Test
    @DisplayName("已登录但缺权限点返回 403 而不是放行")
    void 缺权限返回403() throws Exception {
        // TENANT_MEMBER 是「仅只读」的内置角色，权限点为空
        建立已登录会话(TENANT_ID, "TENANT_MEMBER");

        perform(get("/api/v1/iam/users"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("权限点粒度有效：能查用户，但没有重置密码权限")
    void 权限点粒度有效() throws Exception {
        // TENANT_ADMIN 有 iam:user:view，但没有 iam:user:reset-password
        建立已登录会话(TENANT_ID, "TENANT_ADMIN");

        perform(get("/api/v1/iam/users")).andExpect(status().isOk());

        perform(post("/api/v1/iam/users/1/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"newPassword":"Another@Test2026","confirmed":true}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }
}
