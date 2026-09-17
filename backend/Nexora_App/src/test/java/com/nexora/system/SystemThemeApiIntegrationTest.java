package com.nexora.system;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.AbstractIntegrationTest;
import com.nexora.core.tenant.TenantContext;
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
 * 主题接口集成测试（{@code 04-api-contract.md} §9）。
 *
 * <p>验证从 Controller 到数据库的完整链路。这里<strong>必须</strong>跑真实数据库：
 * {@code sys_theme.variables} 是 {@code jsonb}，而 MyBatis 默认按 {@code varchar}
 * 绑定参数，PostgreSQL 会直接拒绝——这个错误在单元测试与内存桩里永远看不见
 * （M01 就是因此把同类的列从 {@code jsonb} 降成了 {@code text}）。
 *
 * <p>租户上下文按真实调用链设置（生产由登录后的租户切换写入），
 * 而不是让请求体自报租户。
 */
@AutoConfigureMockMvc
@Transactional
class SystemThemeApiIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT_ID = 9_500_001L;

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

    @Test
    @DisplayName("主题列表返回启动时写入的平台默认主题，变量为白名单键")
    void 列表返回平台默认主题() throws Exception {
        mockMvc.perform(get("/api/v1/system/themes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.data[0].themeCode").value("default"))
                .andExpect(jsonPath("$.data[0].name").value("默认主题"))
                .andExpect(jsonPath("$.data[0].isDefault").value(true))
                .andExpect(jsonPath("$.data[0].variables.primaryColor").value("#111827"))
                .andExpect(jsonPath("$.data[0].variables.borderRadius").value("6px"));
    }

    @Test
    @DisplayName("保存主题后读取到的是租户覆盖值（jsonb 往返成功）")
    void 保存后读取到租户覆盖值() throws Exception {
        mockMvc.perform(put("/api/v1/system/themes/default")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"品牌主题","variables":{"primaryColor":"#2563EB","borderRadius":"2px"}}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.themeCode").value("default"))
                .andExpect(jsonPath("$.data.name").value("品牌主题"))
                .andExpect(jsonPath("$.data.isDefault").value(true))
                .andExpect(jsonPath("$.data.variables.primaryColor").value("#2563EB"))
                .andExpect(jsonPath("$.data.variables.borderRadius").value("2px"));

        // 同码时租户覆盖平台默认，因此列表里仍只有一条 default，且取值是刚写入的
        mockMvc.perform(get("/api/v1/system/themes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].variables.primaryColor").value("#2563EB"));
    }

    @Test
    @DisplayName("名称缺省时沿用原名称（部分更新语义）")
    void 名称缺省沿用原名() throws Exception {
        mockMvc.perform(put("/api/v1/system/themes/default")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"variables":{"primaryColor":"#2563EB"}}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("默认主题"));
    }

    @Test
    @DisplayName("白名单外的变量键被拒绝：SYS_THEME_VARIABLE_NOT_ALLOWED")
    void 白名单外的变量键被拒绝() throws Exception {
        mockMvc.perform(put("/api/v1/system/themes/default")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"variables":{"backgroundImage":"url(https://evil/x.png)"}}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SYS_THEME_VARIABLE_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("不存在的主题编码返回 SYS_THEME_NOT_FOUND，而不是顺手创建一套")
    void 不存在的主题编码被拒绝() throws Exception {
        mockMvc.perform(put("/api/v1/system/themes/not-exists")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"variables":{"primaryColor":"#2563EB"}}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SYS_THEME_NOT_FOUND"));
    }

    @Test
    @DisplayName("漏传 variables 报校验错误，不静默当成清空所有变量")
    void 漏传变量报校验错误() throws Exception {
        mockMvc.perform(put("/api/v1/system/themes/default")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"只剩名称"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
