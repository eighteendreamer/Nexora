package com.nexora.tenant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.core.module.ModuleRegistry;
import com.nexora.core.tenant.TenantContext;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/**
 * 租户 HTTP 接口集成测试。
 *
 * <p>验证从 Controller 到数据库的完整链路，以及实施文档 §44/§45 定义的
 * 响应契约：统一响应体四字段、TraceId 回传、错误码映射。
 *
 * <p>同时覆盖模块启停守卫：模块禁用后写操作被拒、读操作放行。
 *
 * <p><strong>登录态</strong>：租户生命周期是<strong>平台运营</strong>的职责，
 * 因此用例以持有内置角色 {@code PLATFORM_ADMIN} 的账号发起请求——这与真实场景一致，
 * 而不是给测试账号配一堆权限点。租户上下文绑定到该账号所属租户，权限判定据此展开。
 */
class TenantApiIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT_ID = 9_100_001L;

    @Autowired
    private ModuleRegistry moduleRegistry;

    @BeforeEach
    void 建立平台管理员会话() throws Exception {
        TenantContext.set(String.valueOf(TENANT_ID));
        建立已登录会话(TENANT_ID, "PLATFORM_ADMIN");
    }

    @AfterEach
    void 清理租户上下文() {
        TenantContext.clear();
    }

    private static String 唯一编码() {
        return "t-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private String 创建租户Json(String code) {
        return """
                {"code":"%s","name":"接口测试租户","ownerUserId":"u-owner-1"}
                """.formatted(code);
    }

    private long 创建租户(String code) throws Exception {
        String body = perform(post("/api/v1/tenants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(创建租户Json(code)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return 提取Id(body);
    }

    private static long 提取Id(String json) {
        int idx = json.indexOf("\"id\":");
        int start = idx + 5;
        int end = start;
        while (end < json.length() && Character.isDigit(json.charAt(end))) {
            end++;
        }
        return Long.parseLong(json.substring(start, end));
    }

    // ------------------------------------------------------------ 响应契约

    @Test
    @DisplayName("创建租户应返回统一响应体四字段并回传 TraceId")
    void 创建租户响应契约() throws Exception {
        perform(post("/api/v1/tenants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(创建租户Json(唯一编码())))
                .andExpect(status().isCreated())
                .andExpect(header().exists("X-Trace-Id"))
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.message").value("success"))
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.data.code").isNotEmpty())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                // 推导字段不应出现在响应体（§45 只定义四个字段）
                .andExpect(jsonPath("$.success").doesNotExist());
    }

    @Test
    @DisplayName("新建租户应能读到默认配置与开关，且来源标记为代码默认值")
    void 新建租户应能读到默认值() throws Exception {
        long id = 创建租户(唯一编码());

        // 默认值不落库，由读取时动态解析并合并（见 03-database-design.md 第 6 节）
        perform(get("/api/v1/tenants/{id}/settings", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[?(@.key=='tenant.profile.timezone')].value")
                        .value("Asia/Shanghai"))
                .andExpect(jsonPath("$.data[?(@.key=='tenant.profile.timezone')].source")
                        .value("CODE"));

        perform(get("/api/v1/tenants/{id}/features", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(5))
                // database-readonly 是安全默认值，必须默认开启
                .andExpect(jsonPath("$.data[?(@.featureKey=='database-readonly')].enabled")
                        .value(true))
                .andExpect(jsonPath("$.data[?(@.featureKey=='database-readonly')].source")
                        .value("CODE"));
    }

    // ------------------------------------------------------------ 错误码

    @Test
    @DisplayName("编码格式非法应返回校验错误")
    void 编码格式非法() throws Exception {
        perform(post("/api/v1/tenants")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(创建租户Json("INVALID_CODE")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("查询不存在的租户应返回租户不存在")
    void 租户不存在() throws Exception {
        perform(get("/api/v1/tenants/{id}", 999_999_999L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TENANT_NOT_FOUND"));
    }

    @Test
    @DisplayName("高危操作未二次确认应被拒绝")
    void 禁用需二次确认() throws Exception {
        long id = 创建租户(唯一编码());

        perform(post("/api/v1/tenants/{id}/disable", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"测试\",\"confirmed\":false}"))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
    }

    @Test
    @DisplayName("二次确认后禁用应成功，且状态变更可见")
    void 禁用成功() throws Exception {
        long id = 创建租户(唯一编码());

        perform(post("/api/v1/tenants/{id}/disable", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"合同到期\",\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DISABLED"));

        perform(get("/api/v1/tenants/{id}", id))
                .andExpect(jsonPath("$.data.status").value("DISABLED"));
    }

    @Test
    @DisplayName("移除最后一个所有者应被拒绝")
    void 移除最后一个所有者被拒() throws Exception {
        long id = 创建租户(唯一编码());

        perform(delete("/api/v1/tenants/{id}/members/{userId}", id, "u-owner-1")
                        .param("reason", "测试"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANT_LAST_OWNER"));
    }

    @Test
    @DisplayName("归档后再变更应返回租户已归档")
    void 归档后不可变更() throws Exception {
        long id = 创建租户(唯一编码());

        perform(post("/api/v1/tenants/{id}/archive", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"客户流失\",\"confirmed\":true}"))
                .andExpect(status().isOk());

        perform(post("/api/v1/tenants/{id}/enable", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"尝试恢复\",\"confirmed\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TENANT_ARCHIVED"));
    }

    @Test
    @DisplayName("高危操作缺失二次确认字段应返回校验错误而非静默当作未确认")
    void 缺失确认字段应校验失败() throws Exception {
        long id = 创建租户(唯一编码());

        // confirmed 刻意用装箱类型 + 必填：漏传时必须显式报错，
        // 而不是被缺省成 false —— 二次确认的价值就在于必须显式表达
        perform(post("/api/v1/tenants/{id}/disable", id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"测试\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    // ------------------------------------------------------------ 模块启停

    @Test
    @DisplayName("模块禁用后写操作被拒、读操作放行")
    void 模块禁用守卫() throws Exception {
        long id = 创建租户(唯一编码());

        // 覆盖模块注册状态，模拟 nexora.modules.tenant.enabled=false
        切换模块启用状态(false);
        try {
            perform(get("/api/v1/tenants/{id}", id))
                    .andExpect(status().isOk());

            perform(post("/api/v1/tenants/{id}/disable", id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reason\":\"测试\",\"confirmed\":true}"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("MODULE_DISABLED"));
        } finally {
            // 恢复，避免影响同一上下文中的其它用例
            切换模块启用状态(true);
        }
    }

    private void 切换模块启用状态(boolean enabled) {
        moduleRegistry
                .find("tenant")
                .ifPresent(module -> moduleRegistry.register(module.withEnabled(enabled)));
    }

    // ------------------------------------------------------------ 租户隔离

    @Test
    @DisplayName("两个租户的配置互不干扰")
    void 租户配置隔离() throws Exception {
        long tenantA = 创建租户(唯一编码());
        long tenantB = 创建租户(唯一编码());

        perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/v1/tenants/{id}/settings/{key}", tenantA,
                                "tenant.profile.timezone")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"Asia/Tokyo\",\"valueType\":\"STRING\"}"))
                .andExpect(status().isOk());

        perform(get("/api/v1/tenants/{id}/settings/{key}/resolved", tenantA,
                        "tenant.profile.timezone"))
                .andExpect(jsonPath("$.data.value").value("Asia/Tokyo"))
                .andExpect(jsonPath("$.data.source").value("TENANT"));

        // 租户 B 未覆盖，应回退到代码默认值
        perform(get("/api/v1/tenants/{id}/settings/{key}/resolved", tenantB,
                        "tenant.profile.timezone"))
                .andExpect(jsonPath("$.data.value").value("Asia/Shanghai"))
                .andExpect(jsonPath("$.data.source").value("CODE"));
    }
}
