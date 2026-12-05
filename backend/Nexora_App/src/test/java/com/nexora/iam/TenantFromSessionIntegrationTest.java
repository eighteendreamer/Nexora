package com.nexora.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.dev33.satoken.stp.StpUtil;
import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.core.tenant.TenantContext;
import com.nexora.core.tenant.TenantSession;
import com.nexora.iam.infrastructure.TenantContextInterceptor;
import com.nexora.tenant.domain.model.MemberType;
import com.nexora.tenant.domain.model.Tenant;
import com.nexora.tenant.domain.model.TenantCode;
import com.nexora.tenant.domain.model.TenantMember;
import com.nexora.tenant.domain.model.TenantName;
import com.nexora.tenant.domain.repository.TenantMemberRepository;
import com.nexora.tenant.domain.repository.TenantRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/**
 * 从真实登录会话推导租户，验证请求头无法覆盖身份，以及跨租户切换不会破坏原会话。
 *
 * <p>不手工绑定 TenantContext，确保 HTTP 身份、租户和实际权限经过同一条链路。
 */
class TenantFromSessionIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT_ID = 9_720_001L;
    private static final long OTHER_TENANT_ID = 9_720_002L;

    @Autowired
    private TenantMemberRepository memberRepository;

    @Autowired
    private TenantRepository tenantRepository;

    @Test
    @DisplayName("已登录后不带 X-Tenant-Id，靠会话也能通过租户校验")
    void 会话提供租户后无需请求头() throws Exception {
        String token = 建立已登录会话(TENANT_ID, "TENANT_OWNER");
        assertThat(TenantContext.get()).isNull();
        mockMvc.perform(get("/api/v1/iam/users").header("nexora-token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"));
        mockMvc.perform(get("/api/v1/system/configs").header("nexora-token", token))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("会话优先于请求头：带别人的租户头，仍以会话中的租户为准")
    void 请求头不能覆盖会话中的租户() throws Exception {
        String token = 建立已登录会话(TENANT_ID, "TENANT_OWNER");
        String username = "sess" + System.nanoTime();
        perform(post("/api/v1/iam/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"%s","displayName":"会话租户测试","password":"%s"}
                                """.formatted(username, TEST_PASSWORD)))
                .andExpect(status().isCreated());
        mockMvc.perform(get("/api/v1/iam/users")
                        .header("nexora-token", token)
                        .header(TenantContextInterceptor.TENANT_HEADER, String.valueOf(OTHER_TENANT_ID))
                        .param("keyword", username))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(get("/api/v1/iam/auth/me")
                        .header("nexora-token", token)
                        .header(TenantContextInterceptor.TENANT_HEADER, String.valueOf(OTHER_TENANT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenantId").value(TENANT_ID));
    }

    @Test
    @DisplayName("登录把租户写进会话：TenantSession 能按账号读回")
    void 登录后会话中存在租户() throws Exception {
        String token = 建立已登录会话(TENANT_ID, "TENANT_OWNER");
        String loginId = String.valueOf(StpUtil.getLoginIdByToken(token));
        assertThat(TenantSession.from(loginId)).isEqualTo(String.valueOf(TENANT_ID));
    }

    @Test
    @DisplayName("登出清掉会话中的租户")
    void 登出后会话中不再有租户() throws Exception {
        String token = 建立已登录会话(TENANT_ID, "TENANT_OWNER");
        String loginId = String.valueOf(StpUtil.getLoginIdByToken(token));
        assertThat(TenantSession.from(loginId)).isEqualTo(String.valueOf(TENANT_ID));
        mockMvc.perform(post("/api/v1/iam/auth/logout").header("nexora-token", token))
                .andExpect(status().isOk());
        assertThat(TenantSession.from(loginId)).isNull();
    }

    @Test
    @DisplayName("业务租户当前用户响应包含服务端真实 tenantId")
    void 当前用户返回业务租户() throws Exception {
        建立已登录会话(TENANT_ID, "TENANT_OWNER");
        perform(get("/api/v1/iam/auth/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenantId").value(TENANT_ID))
                .andExpect(jsonPath("$.data.user.id").value(currentUserId));
    }

    @Test
    @DisplayName("平台当前用户明确返回 tenantId=0，不被业务租户请求头覆盖")
    void 当前用户返回平台租户() throws Exception {
        建立已登录会话(0L, "PLATFORM_ADMIN");
        perform(get("/api/v1/iam/auth/me")
                        .header(TenantContextInterceptor.TENANT_HEADER, String.valueOf(TENANT_ID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenantId").value(0))
                .andExpect(jsonPath("$.data.roles[0].code").value("PLATFORM_ADMIN"));
    }

    @Test
    @DisplayName("即使具有目标租户成员关系，跨租户切换仍拒绝且原身份权限可用")
    void 成员关系不能替代目标租户账号() throws Exception {
        验证跨租户切换保留身份(TENANT_ID, "TENANT_OWNER", "iam/users");
    }

    @Test
    @DisplayName("平台管理员跨租户切换被拒，保留平台身份和平台权限")
    void 平台不能通过切换接口进入业务租户() throws Exception {
        验证跨租户切换保留身份(0L, "PLATFORM_ADMIN", "tenants");
    }

    @Test
    @DisplayName("无成员关系的跨租户切换返回明确 403")
    void 切到非所属租户被拒() throws Exception {
        String token = 建立已登录会话(TENANT_ID, "TENANT_OWNER");
        perform(post("/api/v1/tenants/switch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":" + OTHER_TENANT_ID + "}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TENANT_NOT_ACCESSIBLE"));
        assertThat(TenantSession.from(StpUtil.getLoginIdByToken(token)))
                .isEqualTo(String.valueOf(TENANT_ID));
    }

    @Test
    @DisplayName("同租户兼容请求可成功，身份和租户保持一致")
    void 同租户确认不会改变身份() throws Exception {
        long tenantId = 落库租户("same-target");
        String token = 建立已登录会话(tenantId, "TENANT_OWNER");
        Object userId = StpUtil.getLoginIdByToken(token);
        memberRepository.save(TenantMember.create(tenantId, String.valueOf(userId), MemberType.MEMBER, "test"));
        perform(post("/api/v1/tenants/switch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":" + tenantId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(tenantId));
        assertThat(TenantSession.from(userId)).isEqualTo(String.valueOf(tenantId));
        perform(get("/api/v1/iam/auth/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenantId").value(tenantId));
    }

    private void 验证跨租户切换保留身份(long tenantId, String role, String permissionEndpoint) throws Exception {
        String token = 建立已登录会话(tenantId, role);
        Object userId = StpUtil.getLoginIdByToken(token);
        long target = 落库租户("cross-" + tenantId);
        memberRepository.save(TenantMember.create(target, String.valueOf(userId), MemberType.MEMBER, "test"));
        assertThat(memberRepository.findActiveTenantIdsByUser(String.valueOf(userId))).contains(target);
        perform(post("/api/v1/tenants/switch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\":" + target + "}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TENANT_NOT_ACCESSIBLE"));
        assertThat(TenantSession.from(userId)).isEqualTo(String.valueOf(tenantId));
        perform(get("/api/v1/iam/auth/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tenantId").value(tenantId))
                .andExpect(jsonPath("$.data.user.id").value(currentUserId));
        perform(get("/api/v1/" + permissionEndpoint)).andExpect(status().isOk());
    }

    private long 落库租户(String tag) {
        return tenantRepository.save(Tenant.create(
                TenantCode.of("sess-" + tag), TenantName.of("会话租户测试"), null, "test-fixture")).getId();
    }
}
