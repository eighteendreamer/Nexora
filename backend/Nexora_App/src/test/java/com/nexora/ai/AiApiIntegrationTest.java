package com.nexora.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.ai.domain.model.TokenUsage;
import com.nexora.ai.domain.port.ChatCompletionPort;
import com.nexora.ai.domain.port.ChatResponse;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.config.ResolvedConfig;
import com.nexora.system.api.SystemConfigFacade;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/**
 * M22 的 Web 层集成测试（{@code 09} 用例 2223–2232）。
 *
 * <h2>⚠️ 模型调用用替身（{@code @MockitoBean ChatCompletionPort}）</h2>
 * <p>本类**不测真模型**（需要外网与密钥，且输出不确定）。
 * 它测的是「拿到模型输出**之后**本模块怎么处理」：解析、落库、状态机、权限、限流。
 * ⚠️ 因此 {@code complete(...)} 的返回值就是**被测输入** —— 想测「坏 JSON」就让它返回坏 JSON。
 *
 * <h2>⚠️ 失败调用记录会<b>真的提交</b>（{@code REQUIRES_NEW}）</h2>
 * <p>{@code AiInvoker} 的失败记录脱离测试事务（`01` D2206 的取舍）——
 * 所以断言必须用「相对增量」，不能用「绝对条数」。
 */
@DisplayName("M22 Web 层：428 / 201 / 400 / 429 / 502 / 409 / 403")
class AiApiIntegrationTest extends AuthenticatedApiIntegrationTest {

    /** 主租户。 */
    private static final long TENANT = 9_220_101L;

    /** 日上限用例专用租户（⚠️ 与主租户分开：失败记录会真提交，避免互相干扰）。 */
    private static final long LIMIT_TENANT = 9_220_102L;

    /** 一个不存在的连接 id（M17 门面会返回空 → 执行失败路径）。 */
    private static final long MISSING_CONNECTION = 9_999_999L;

    @MockitoBean
    private ChatCompletionPort chatPort;

    @MockitoBean
    private SystemConfigFacade systemConfigFacade;

    private long providerId;

    @BeforeEach
    void setUp() throws Exception {
        建立已登录会话(TENANT, "TENANT_OWNER");
        // ⚠️ 默认让模型返回一个合法的分析 JSON；具体用例再按需覆盖
        when(chatPort.complete(any(), any(), any())).thenReturn(jsonResponse("""
                {"summary":"CPU 在 14:02 出现尖刺","findings":[
                  {"kind":"ANOMALY","summary":"CPU 14:02–14:06 达到 98%"},
                  {"kind":"ROOT_CAUSE","summary":"与 14:01 的部署批次时间吻合"},
                  {"kind":"SUGGESTED_ACTION","summary":"回滚 release-2026-10-20-3"}]}
                """));
        providerId = idOf(perform(post("/api/v1/ai/providers")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"code":"fake-openai-%d","baseUrl":"https://api.example.com/v1",
                         "model":"gpt-4o-mini","apiKey":"sk-test-key-123456",
                         "supportsJsonSchema":true,"confirmed":true}
                        """.formatted(System.nanoTime())))
                .andExpect(status().isCreated()));
    }

    @Test
    @DisplayName("2223 建 provider 缺 confirmed → 428")
    void 建Provider缺确认428() throws Exception {
        perform(post("/api/v1/ai/providers")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"code":"x-%d","baseUrl":"https://a.example.com","model":"m"}
                        """.formatted(System.nanoTime())))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
    }

    @Test
    @DisplayName("⚠️ 2224 建 provider → 201，响应里<b>没有</b> apiKey（只有 hasApiKey）")
    void 建Provider不返回密钥() throws Exception {
        perform(post("/api/v1/ai/providers")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"code":"p-%d","baseUrl":"https://b.example.com","model":"m",
                         "apiKey":"sk-another-secret","confirmed":true}
                        """.formatted(System.nanoTime())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.hasApiKey").value(true))
                // ⚠️ 连掩码都不给：形状上不存在这个字段（D2205）
                .andExpect(jsonPath("$.data.apiKey").doesNotExist())
                .andExpect(jsonPath("$.data.encryptedApiKey").doesNotExist());
    }

    @Test
    @DisplayName("2225 分析 → 201 + 三条 findings（分组不丢）")
    void 分析成功() throws Exception {
        perform(post("/api/v1/ai/ops/analyses")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"subject":"prod 集群","context":"cpu: 92%","confirmed":true}
                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.findings.length()").value(3))
                .andExpect(jsonPath("$.data.findings[0].kind").value("ANOMALY"))
                .andExpect(jsonPath("$.data.findings[2].kind").value("SUGGESTED_ACTION"))
                .andExpect(jsonPath("$.data.invocationId").isNumber());
    }

    @Test
    @DisplayName("⚠️ 2226 上下文超上限 → 400 AI_CONTEXT_TOO_LARGE（不截断）")
    void 上下文超限400() throws Exception {
        // 把上下文上限压到 10 字符
        when(systemConfigFacade.findInt(anyLong(), eq("nexora.ai.max-context-chars")))
                .thenReturn(Optional.of(ResolvedConfig.ofTenant(10, TENANT)));
        perform(post("/api/v1/ai/ops/analyses")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"subject":"s","context":"这是一段明显超过十个字符的上下文","confirmed":true}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AI_CONTEXT_TOO_LARGE"));
    }

    @Test
    @DisplayName("⚠️ 2227 日上限 → 429（第二次调用被拦）")
    void 日上限429() throws Exception {
        建立已登录会话(LIMIT_TENANT, "TENANT_OWNER");
        when(systemConfigFacade.findInt(anyLong(), eq("nexora.ai.daily-call-limit")))
                .thenReturn(Optional.of(ResolvedConfig.ofTenant(1, LIMIT_TENANT)));
        String body = """
                {"subject":"s","context":"cpu 90%","confirmed":true}
                """;
        perform(post("/api/v1/ai/ops/analyses")
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        perform(post("/api/v1/ai/ops/analyses")
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("AI_CALL_LIMIT_EXCEEDED"));
    }

    @Test
    @DisplayName("⚠️ 2228 桩返回坏 JSON → 502 AI_OUTPUT_INVALID，且<b>不产生</b>分析")
    void 坏JSON不产生结论() throws Exception {
        long before = countAnalyses();
        when(chatPort.complete(any(), any(), any())).thenReturn(jsonResponse("这不是 JSON"));
        perform(post("/api/v1/ai/ops/analyses")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"subject":"bad","context":"x","confirmed":true}
                        """))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("AI_OUTPUT_INVALID"));
        assertThat(countAnalyses())
                .as("⚠️ 失败的调用不产生分析（02 §3.2：表里每一行都是成功的结论）")
                .isEqualTo(before);
    }

    @Test
    @DisplayName("2229 生成 SQL 提案 → 201 PROPOSED + validationPassed=true")
    void 生成提案() throws Exception {
        when(chatPort.complete(any(), any(), any()))
                .thenReturn(jsonResponse("""
                        {"sql":"select count(*) from orders"}
                        """));
        perform(post("/api/v1/ai/sql/proposals")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"connectionId":1,"naturalLanguage":"查订单总数","confirmed":true}
                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("PROPOSED"))
                .andExpect(jsonPath("$.data.validationPassed").value(true))
                .andExpect(jsonPath("$.data.generatedSql").value("select count(*) from orders"));
    }

    @Test
    @DisplayName("⚠️ 2230 桩返回 DROP TABLE → 仍 201（人能看见），但 validationPassed=false 且执行 400")
    void 写操作SQL被执行拦下() throws Exception {
        when(chatPort.complete(any(), any(), any()))
                .thenReturn(jsonResponse("""
                        {"sql":"drop table orders"}
                        """));
        long proposalId = idOf(perform(post("/api/v1/ai/sql/proposals")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"connectionId":1,"naturalLanguage":"删掉订单表","confirmed":true}
                        """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.validationPassed").value(false))
                .andExpect(jsonPath("$.data.validationMessage").isNotEmpty()));
        perform(post("/api/v1/ai/sql/proposals/" + proposalId + "/execute")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0,\"confirmed\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AI_SQL_NOT_READ_ONLY"));
    }

    @Test
    @DisplayName("⚠️ 2231 重复执行同一提案 → 409 AI_ILLEGAL_TRANSITION")
    void 重复执行409() throws Exception {
        when(chatPort.complete(any(), any(), any()))
                .thenReturn(jsonResponse("""
                        {"sql":"select 1"}
                        """));
        long proposalId = idOf(perform(post("/api/v1/ai/sql/proposals")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"connectionId":1,"naturalLanguage":"查常量","confirmed":true}
                        """))
                .andExpect(status().isCreated()));
        // ⚠️ 连接 1 在本环境不存在 → 第一次执行会是 400（执行失败并把状态置 FAILED）
        perform(post("/api/v1/ai/sql/proposals/" + proposalId + "/execute")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0,\"confirmed\":true}"));
        // 再执行一次：状态已不是 PROPOSED → 409（**不是**再读一次库）
        perform(post("/api/v1/ai/sql/proposals/" + proposalId + "/execute")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\":0,\"confirmed\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AI_ILLEGAL_TRANSITION"));
    }

    @Test
    @DisplayName("⚠️ 2232 成员（只有 ai:view）调分析 → 403；看列表 → 200")
    void 成员无权调用() throws Exception {
        String memberToken = 建立额外会话(TENANT, "TENANT_MEMBER");
        performAs(memberToken, post("/api/v1/ai/ops/analyses")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"subject":"s","context":"x","confirmed":true}
                        """))
                .andExpect(status().isForbidden());
        performAs(memberToken, get("/api/v1/ai/ops/analyses"))
                .andExpect(status().isOk());
        performAs(memberToken, get("/api/v1/ai/invocations"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("⚠️ 2222d 模型超时 → 504 AI_TIMEOUT（与 502 分开）")
    void 超时是504() throws Exception {
        when(chatPort.complete(any(), any(), any())).thenThrow(new NexoraException(
                com.nexora.ai.domain.AiErrorCode.AI_TIMEOUT, "模型响应超时"));
        perform(post("/api/v1/ai/ops/analyses")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"subject":"s","context":"x","confirmed":true}
                        """))
                .andExpect(status().isGatewayTimeout())
                .andExpect(jsonPath("$.code").value("AI_TIMEOUT"));
    }

    // ── 夹具 ────────────────────────────────────────────────────────────

    private static ChatResponse jsonResponse(String content) {
        return new ChatResponse(content, TokenUsage.exact(12, 34), "gpt-4o-mini");
    }

    private long countAnalyses() throws Exception {
        String body = perform(get("/api/v1/ai/ops/analyses?page=1&pageSize=1"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        Number total = JsonPath.read(body, "$.data.total");
        return total.longValue();
    }

    private static long idOf(ResultActions actions) throws Exception {
        String body = actions.andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(body, "$.data.id");
        return id.longValue();
    }
}
