package com.nexora.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nexora.AuthenticatedApiIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/**
 * M21 的 Web 层集成测试（{@code 09} 用例 2159–2169）。
 *
 * <h2>⚠️ 本类验的是<b>契约细节</b>，不是业务规则</h2>
 * <p>业务规则（金额计算 / 状态机 / 累计退款）已有 63 个单元测试；
 * 本类只验 Web 层独有的四件事：<b>状态码</b>（201 vs 200 vs 409 vs 428）、
 * <b>「没有订阅」是 200 + null</b>、<b>出账幂等</b>、<b>权限 403</b>。
 *
 * <p>⚠️ 走真实登录（基类 {@code 建立已登录会话}），不伪造会话 ——
 * 否则「租户解析 + 权限拦截」这两段就没被覆盖（{@code MEMORY.md} 2.12）。
 */
@DisplayName("M21 Web 层：428 / 201 / 200 / 409 / 403 / 出账幂等")
class BillingApiIntegrationTest extends AuthenticatedApiIntegrationTest {

    /** 有订阅的主租户。 */
    private static final long TENANT = 9_210_101L;

    /** 一个<b>没有订阅</b>的租户（验 200 + null）。 */
    private static final long EMPTY_TENANT = 9_210_102L;

    private long productId;

    private long planId;

    @BeforeEach
    void setUp() throws Exception {
        // TENANT_OWNER 持有 billing: 前缀（TENANT_COMMON_CROSS）→ 4 个点全有
        建立已登录会话(TENANT, "TENANT_OWNER");
        // ⚠️ 商品与套餐走**接口**建（顺带覆盖端点 2 / 4），不走仓储 ——
        //    它们是本类所有用例的前置，用接口建能保证「前端能做的，测试也能做」。
        productId = idOf(perform(post("/api/v1/billing/products")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"code":"prod-%d","name":"专业版商品","confirmed":true}
                        """.formatted(System.nanoTime())))
                .andExpect(status().isCreated()));
        planId = idOf(perform(post("/api/v1/billing/plans")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"productId":%d,"code":"plan-%d","name":"专业版（月付）",
                         "priceMinor":9900,"currency":"CNY","billingPeriod":"MONTH",
                         "trialDays":14,"confirmed":true}
                        """.formatted(productId, System.nanoTime())))
                .andExpect(status().isCreated()));
    }

    @Test
    @DisplayName("2159 建订阅缺 confirmed → 428 CONFIRMATION_REQUIRED")
    void 建订阅缺确认428() throws Exception {
        perform(post("/api/v1/billing/subscriptions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"planId\":%d}".formatted(planId)))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
    }

    @Test
    @DisplayName("2160 建订阅 → 201 TRIALING（套餐带 14 天试用）")
    void 建订阅201试用中() throws Exception {
        perform(post("/api/v1/billing/subscriptions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"planId\":%d,\"confirmed\":true}".formatted(planId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("TRIALING"))
                .andExpect(jsonPath("$.data.trialEndsAt").isNotEmpty())
                // ⚠️ 周期在**建订阅时算一次**（04 §3.1）—— 两个字段都必须有值
                .andExpect(jsonPath("$.data.currentPeriodStart").isNotEmpty())
                .andExpect(jsonPath("$.data.currentPeriodEnd").isNotEmpty());
    }

    @Test
    @DisplayName("2161 已有活跃订阅再建 → 409 SUBSCRIPTION_EXISTS")
    void 已有活跃订阅409() throws Exception {
        建订阅();
        perform(post("/api/v1/billing/subscriptions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"planId\":%d,\"confirmed\":true}".formatted(planId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BILLING_SUBSCRIPTION_EXISTS"));
    }

    @Test
    @DisplayName("⚠️ 2162 没有订阅的租户 → 200 且 data 为 null（不是 404）")
    void 无订阅返回200与null() throws Exception {
        String emptyTenantToken = 建立额外会话(EMPTY_TENANT, "TENANT_OWNER");
        String body = performAs(emptyTenantToken, get("/api/v1/billing/subscription"))
                .andExpect(status().isOk())
                // ⚠️ 平台的信封对 null 用 @JsonInclude(NON_NULL) → **data 键整个不出现**
                //    （实测：{"code":"SUCCESS","message":"success","traceId":"..."}）。
                //    因此断言「data 不存在」而不是「data 是 null」——
                //    后者永远红，而且红的原因与业务无关（MEMORY.md 5.1：别断言整段文本）。
                .andExpect(jsonPath("$.data").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(body)
                .as("新租户没有订阅是正常状态 —— 404 会让前端给用户看一个红条")
                .contains("\"code\":\"SUCCESS\"");
    }

    @Test
    @DisplayName("⚠️ 2163 出账 201；同周期再出 → 200 且是**同一张**")
    void 出账幂等() throws Exception {
        long subscriptionId = 建订阅();
        long firstId = idOf(出账(subscriptionId).andExpect(status().isCreated()));
        long secondId = idOf(出账(subscriptionId).andExpect(status().isOk()));
        assertThat(secondId)
                .as("⚠️ 同周期重复出账返回**已有那张**（01 D2108）—— 两张账单 = 收两次钱")
                .isEqualTo(firstId);
    }

    @Test
    @DisplayName("2164 对 DRAFT 账单发起支付 → 409 INVOICE_NOT_OPEN")
    void 草稿账单不能支付() throws Exception {
        long subscriptionId = 建订阅();
        long invoiceId = idOf(出账(subscriptionId).andExpect(status().isCreated()));
        perform(post("/api/v1/billing/invoices/" + invoiceId + "/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"confirmed\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BILLING_INVOICE_NOT_OPEN"));
    }

    @Test
    @DisplayName("⚠️ 2165 确认支付 → 账单变 PAID + paidAt 非空（一次事务三件事）")
    void 确认支付后账单已付() throws Exception {
        long subscriptionId = 建订阅();
        long invoiceId = 开单(subscriptionId);
        long paymentId = idOf(perform(post("/api/v1/billing/invoices/" + invoiceId + "/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"confirmed\":true}"))
                .andExpect(status().isCreated()));

        perform(patch("/api/v1/billing/payments/" + paymentId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"CONFIRM\",\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUCCEEDED"));

        // ⚠️ 从**账单侧**读回来 —— 只断言支付返回体证明不了「账单也变了」
        perform(get("/api/v1/billing/invoices"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].id").value(invoiceId))
                .andExpect(jsonPath("$.data.records[0].status").value("PAID"))
                .andExpect(jsonPath("$.data.records[0].paidAt").isNotEmpty());
    }

    @Test
    @DisplayName("⚠️ 2166 退款累计超过支付金额 → 400 REFUND_EXCEEDS_PAID")
    void 退款累计超限400() throws Exception {
        long subscriptionId = 建订阅();
        long invoiceId = 开单(subscriptionId);
        long paymentId = 确认支付(invoiceId);

        // 第一笔：全额退 —— 允许（累计 == 支付额）
        perform(post("/api/v1/billing/payments/" + paymentId + "/refunds")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amountMinor":9900,"reason":"服务未使用","confirmed":true}
                        """))
                .andExpect(status().isCreated());
        // 第二笔：再退 1 分 —— 累计 9901 > 9900
        perform(post("/api/v1/billing/payments/" + paymentId + "/refunds")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amountMinor":1,"reason":"多退一分","confirmed":true}
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BILLING_REFUND_EXCEEDS_PAID"));

        // ⚠️ 反例配套：被拒之后**累计没有被推进** —— 否则下一次合法退款会被误拒
        perform(get("/api/v1/billing/payments/" + paymentId + "/refunds"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test
    @DisplayName("⚠️ 2167 成员（只有 billing:view）调出账 / 确认支付 → 403")
    void 成员无权动钱403() throws Exception {
        long subscriptionId = 建订阅();
        long invoiceId = 开单(subscriptionId);
        long paymentId = idOf(perform(post("/api/v1/billing/invoices/" + invoiceId + "/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"confirmed\":true}"))
                .andExpect(status().isCreated()));

        String memberToken = 建立额外会话(TENANT, "TENANT_MEMBER");

        // 出账要 billing:invoice —— 成员没有
        performAs(memberToken, post("/api/v1/billing/subscriptions/" + subscriptionId + "/invoices")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"confirmed\":true}"))
                .andExpect(status().isForbidden());

        // 确认到账要 billing:payment —— 成员也没有
        performAs(memberToken, patch("/api/v1/billing/payments/" + paymentId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"CONFIRM\",\"confirmed\":true}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("⚠️ 2168 成员只有 view：看账单 200、看订阅 200（账单透明）")
    void 成员可读账单() throws Exception {
        long subscriptionId = 建订阅();
        开单(subscriptionId);
        String memberToken = 建立额外会话(TENANT, "TENANT_MEMBER");

        performAs(memberToken, get("/api/v1/billing/invoices"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records.length()").value(1));
        performAs(memberToken, get("/api/v1/billing/subscription"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("TRIALING"));
    }

    @Test
    @DisplayName("⚠️ 2169 用量：默认有条数上限，limit 生效")
    void 用量有界() throws Exception {
        for (int index = 0; index < 3; index++) {
            perform(post("/api/v1/billing/usage")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"metric":"api.calls","quantity":%d,
                             "occurredAt":"2026-10-20T0%d:00:00Z"}
                            """.formatted(10 + index, index)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.id").isNotEmpty());
        }
        perform(get("/api/v1/billing/usage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3));
        // ⚠️ 用量表只增不减 → limit 必须真的夹住（否则前端一打开就是全表扫描）
        perform(get("/api/v1/billing/usage?limit=2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                // 按发生时间**倒序**：最近的一条（09:00）在最前
                .andExpect(jsonPath("$.data[0].occurredAt").value("2026-10-20T02:00:00Z"));
    }

    // ── 夹具 ────────────────────────────────────────────────────────────

    private long 建订阅() throws Exception {
        return idOf(perform(post("/api/v1/billing/subscriptions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"planId\":%d,\"confirmed\":true}".formatted(planId)))
                .andExpect(status().isCreated()));
    }

    private ResultActions 出账(long subscriptionId) throws Exception {
        return perform(post("/api/v1/billing/subscriptions/" + subscriptionId + "/invoices")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"confirmed\":true}"));
    }

    /** 出账 + 开单，返回账单标识（只有 OPEN 才能发起支付）。 */
    private long 开单(long subscriptionId) throws Exception {
        long invoiceId = idOf(出账(subscriptionId).andExpect(status().isCreated()));
        perform(patch("/api/v1/billing/invoices/" + invoiceId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"OPEN\",\"version\":0,\"confirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("OPEN"));
        return invoiceId;
    }

    /** 开单 + 发起支付 + 确认，返回支付标识。 */
    private long 确认支付(long invoiceId) throws Exception {
        long paymentId = idOf(perform(post("/api/v1/billing/invoices/" + invoiceId + "/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"confirmed\":true}"))
                .andExpect(status().isCreated()));
        perform(patch("/api/v1/billing/payments/" + paymentId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"action\":\"CONFIRM\",\"confirmed\":true}"))
                .andExpect(status().isOk());
        return paymentId;
    }

    private static long idOf(ResultActions actions) throws Exception {
        String body = actions.andReturn().getResponse().getContentAsString();
        Number id = JsonPath.read(body, "$.data.id");
        return id.longValue();
    }
}
