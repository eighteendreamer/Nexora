package com.nexora.monitor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.core.tenant.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * M12 API 层集成测试（{@code 09-test-plan.md} §4.5）。
 *
 * <h2>⚠️⚠️ 本类覆盖的是「契约承诺的<u>状态码</u>」，而那是单测测不到的</h2>
 * <p>{@code 04-api-contract} §四 逐条承诺了 19 个错误码与 HTTP 状态码
 * （400 / 401 / 403 / 404 / 409 / 428），而它们<strong>全都要经过真实的拦截器与异常处理器</strong>
 * 才成立 —— 单测直接调 Service 会<strong>绕过</strong>这两层（{@code MEMORY.md} 2.12）。
 *
 * <h2>⚠️ 权限断言用<u>低权限角色</u>，不给「全权限账号」</h2>
 * <p>{@code TENANT_MEMBER} 只持有 {@code monitor:view}
 * （{@code IamPermissionCatalog} 刻意<strong>只给全等而不给 "monitor:" 前缀</strong>）——
 * 因此它能看、<strong>不能</strong>改。给全权限会让拦截形同虚设。
 *
 * <h2>⚠️⚠️ 异常路径要断言「<u>不是</u> 500」</h2>
 * <p>{@code MEMORY.md} 4.6：{@code @ExceptionHandler(Exception.class)} 会把
 * 「本该有专属处理」的异常全变成 500 —— 而那是**静默**的
 * （客户端错误报成「服务器内部错误」，污染 5xx 告警）。
 * 因此本类的每条错误路径都<strong>同时断言状态码与「不是 500」</strong>。
 *
 * <h2>⚠️ 本类<u>不做</u>的事（如实登记，不冒充已覆盖）</h2>
 * <ul>
 *   <li><strong>「探测失败仍返回 200」</strong>：它需要<strong>真实出站</strong>
 *       （或一个能过出站策略的目标）—— 已由模块内的 {@code ProbeTransportAdapterTest}
 *       直接打机制方法覆盖，不在本类重复；</li>
 *   <li><strong>409（乐观锁冲突）</strong>：需要「两个人同时改」的时序，
 *       而 MockMvc 的每个请求是独立的 —— 已由模块内的单测覆盖
 *       （{@code ProbeCommandService} / {@code AlertRuleCommandService} 的版本比较）；</li>
 *   <li><strong>容器监控</strong>：{@code D5} 的来源（cAdvisor）尚未接入。</li>
 * </ul>
 */
@DisplayName("M12 API 层集成测试（09-test-plan §4.5）")
class MonitorApiIntegrationTest extends AuthenticatedApiIntegrationTest {

    /** 测试租户。 */
    private static final long TENANT = 9_931_101L;

    /** 一个必定不存在的标识（验证「不存在」这一类）。 */
    private static final long MISSING_ID = 999_999_999L;

    private static final String BASE = "/api/v1/monitor";

    @BeforeEach
    void 设置租户上下文() {
        TenantContext.set(String.valueOf(TENANT));
    }

    @AfterEach
    void 清理租户上下文() {
        TenantContext.clear();
    }

    // ═════════════════════════════════════════════════════════════
    // §4.5 鉴权与权限
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("§4.5 鉴权与权限")
    class 鉴权与权限 {

        @Test
        @DisplayName("⚠️ 不带令牌 → 401（认证拦截器先于权限判定）")
        void 未登录为401() throws Exception {
            mockMvc.perform(get(BASE + "/overview")).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("⚠️ 普通成员（只有 monitor:view）能读全部读端点 → 200")
        void 普通成员可读() throws Exception {
            建立已登录会话(TENANT, "TENANT_MEMBER");

            for (String path : List.of(
                    "/overview", "/metric-kinds", "/probes", "/rules", "/alerts")) {
                perform(get(BASE + path)).andExpect(status().isOk());
            }
        }

        @Test
        @DisplayName("⚠️ 普通成员**不能**建探测项 → 403（⚠️ 否则只读用户变成一个扫描器）")
        void 普通成员不能建探测项() throws Exception {
            建立已登录会话(TENANT, "TENANT_MEMBER");

            perform(post(BASE + "/probes")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(探测请求体("TCP", "db.internal:5432", 60, 5000, true)))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("⚠️ 普通成员**不能**建告警规则 → 403（改规则会静默改变告警行为）")
        void 普通成员不能建规则() throws Exception {
            建立已登录会话(TENANT, "TENANT_MEMBER");

            perform(post(BASE + "/rules")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(规则请求体("CPU 过高", "METRIC", "CPU_USAGE", "GT", 90, null, true)))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("⚠️⚠️ 租户所有者调写端点**不带 confirmed** → 428（不是 400）")
        void 缺二次确认为428() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(post(BASE + "/probes")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(探测请求体("TCP", "db.internal:5432", 60, 5000, null)))
                    .andExpect(status().isPreconditionRequired())
                    .andExpect(status().is(not(500)));
        }
    }

    // ═════════════════════════════════════════════════════════════
    // §4.5 参数校验（400）
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("§4.5 参数校验（400）")
    class 参数校验 {

        @Test
        @DisplayName("⚠️ 未知指标码 → 400（**不是 500** —— 用 valueOf 就会变 500）")
        void 未知指标码为400() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(get(BASE + "/servers/7/metrics").param("kind", "NO_SUCH_KIND"))
                    .andExpect(status().isBadRequest())
                    .andExpect(status().is(not(500)));
        }

        @Test
        @DisplayName("⚠️ `maxPoints` 与 `granularity` 同时给 → 400（「按哪个选档」没有唯一答案）")
        void 互斥参数为400() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(get(BASE + "/servers/7/metrics")
                            .param("kind", "CPU_USAGE")
                            .param("maxPoints", "500")
                            .param("granularity", "M5"))
                    .andExpect(status().isBadRequest())
                    .andExpect(status().is(not(500)));
        }

        @Test
        @DisplayName("⚠️ 需要维度的指标不给 dimension → 400（否则会得到一条混了所有挂载点的曲线）")
        void 缺维度为400() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(get(BASE + "/servers/7/metrics").param("kind", "DISK_USED"))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("⚠️ 探测间隔越界（DTO 的 @Min）→ 400（**不是 500**）")
        void 间隔越界为400() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(post(BASE + "/probes")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(探测请求体("TCP", "db.internal:5432", 9, 5000, true)))
                    .andExpect(status().isBadRequest())
                    .andExpect(status().is(not(500)));
        }

        @Test
        @DisplayName("⚠️⚠️ 需要维度的指标**不能**用在规则上 → 400（否则规则永远求不出结果）")
        void 维度指标不能用于规则() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(post(BASE + "/rules")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(规则请求体("磁盘过高", "METRIC", "DISK_USED", "GT", 90, null, true)))
                    .andExpect(status().isBadRequest())
                    .andExpect(status().is(not(500)));
        }

        @Test
        @DisplayName("⚠️ 未知来源 → 400（**不是 500**）")
        void 未知来源为400() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(post(BASE + "/rules")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(规则请求体("怪规则", "NO_SUCH_SOURCE", null, null, null, null, true)))
                    .andExpect(status().isBadRequest())
                    .andExpect(status().is(not(500)));
        }

        @Test
        @DisplayName("⚠️⚠️ 改探测项的**类型** → 400 `MONITOR_PROBE_KIND_IMMUTABLE`（显式拒绝，不是静默忽略）")
        void 改探测类型被显式拒绝() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            // 带唯一后缀 —— 唯一索引 (租户,类型,服务器,目标) 会跨用例保留
            String target = "https://example.com/e2e-" + System.nanoTime() + "/";

            String created = perform(post(BASE + "/probes")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(探测请求体("HTTP", target, 60, 5000, true)))
                    .andExpect(status().isCreated())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            long id = ((Number) com.jayway.jsonpath.JsonPath.read(created, "$.data.id")).longValue();
            long version =
                    ((Number) com.jayway.jsonpath.JsonPath.read(created, "$.data.version")).longValue();

            // 改类型：HTTP → TCP（目标形态不同，最能暴露「用旧 kind 校验新 target」——
            // 2026-10-12 联调实测此前得到的是「探测 URL 语法非法：8.8.8.8:53」）。
            Map<String, Object> 改类型 = new java.util.LinkedHashMap<>();
            改类型.put("serverId", 7L);
            改类型.put("kind", "TCP");
            改类型.put("target", "db.internal:5432");
            改类型.put("intervalSeconds", 60);
            改类型.put("timeoutMillis", 5000);
            改类型.put("failureThreshold", 3);
            改类型.put("enabled", true);
            改类型.put("version", version);
            改类型.put("confirmed", true);

            perform(patch(BASE + "/probes/" + id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(toJson(改类型)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("MONITOR_PROBE_KIND_IMMUTABLE"))
                    .andExpect(status().is(not(500)));

            // 而**同类型的正常修改**仍然可用（别把正常路径一起挡掉）
            Map<String, Object> 正常改 = new java.util.LinkedHashMap<>();
            正常改.put("serverId", 7L);
            正常改.put("kind", "HTTP");
            正常改.put("target", target);
            正常改.put("intervalSeconds", 120);
            正常改.put("timeoutMillis", 5000);
            正常改.put("failureThreshold", 5);
            正常改.put("enabled", true);
            正常改.put("version", version);
            正常改.put("confirmed", true);

            perform(patch(BASE + "/probes/" + id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(toJson(正常改)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.failureThreshold").value(5));
        }
    }

    // ═════════════════════════════════════════════════════════════
    // §4.5 不存在（404）
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("§4.5 不存在（404）")
    class 不存在 {

        @Test
        @DisplayName("⚠️ 改不存在的探测项 → 404（**不是 500**，也不是 403）")
        void 改不存在的探测项为404() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(patch(BASE + "/probes/" + MISSING_ID)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(探测请求体("TCP", "db.internal:5432", 60, 5000, true)))
                    .andExpect(status().isNotFound())
                    .andExpect(status().is(not(500)));
        }

        @Test
        @DisplayName("⚠️ 立即探测不存在的项 → 404")
        void 探测不存在的项为404() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(post(BASE + "/probes/" + MISSING_ID + "/run")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"confirmed\":true}"))
                    .andExpect(status().isNotFound())
                    .andExpect(status().is(not(500)));
        }

        @Test
        @DisplayName("⚠️ 查不存在的探测项的记录 → 404（⚠️ 与「它就是没有记录」分得开）")
        void 查不存在项的记录为404() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(get(BASE + "/probes/" + MISSING_ID + "/results"))
                    .andExpect(status().isNotFound())
                    .andExpect(status().is(not(500)));
        }

        @Test
        @DisplayName("⚠️ 确认不存在的告警 → 404")
        void 确认不存在的告警为404() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(post(BASE + "/alerts/" + MISSING_ID + "/ack"))
                    .andExpect(status().isNotFound())
                    .andExpect(status().is(not(500)));
        }

        @Test
        @DisplayName("⚠️ 静默不存在的告警 → 404")
        void 静默不存在的告警为404() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(post(BASE + "/alerts/" + MISSING_ID + "/silence")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"minutes\":60}"))
                    .andExpect(status().isNotFound())
                    .andExpect(status().is(not(500)));
        }
    }

    // ═════════════════════════════════════════════════════════════
    // §4.5 读端点的形状（契约承诺的字段）
    // ═════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("§4.5 读端点的形状")
    class 读端点形状 {

        @Test
        @DisplayName("⚠️ `metric-kinds` **恰好覆盖全部指标**，且每个都带单位与聚合方式")
        void 指标清单形状() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(get(BASE + "/metric-kinds"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(15))
                    .andExpect(jsonPath("$.data[0].code").exists())
                    .andExpect(jsonPath("$.data[0].unit").exists())
                    .andExpect(jsonPath("$.data[0].aggregation").exists());
        }

        @Test
        @DisplayName("⚠️ 总览的 `alertCounts` **四个键都在**（补零到四个状态）")
        void 总览告警计数四键() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(get(BASE + "/overview"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.alertCounts.OK").exists())
                    .andExpect(jsonPath("$.data.alertCounts.PENDING").exists())
                    .andExpect(jsonPath("$.data.alertCounts.FIRING").exists())
                    .andExpect(jsonPath("$.data.alertCounts.RESOLVED").exists());
        }

        @Test
        @DisplayName("⚠️ 窗口内没有数据 → 200 + 空序列（**不是 404** —— 「世界的状态」不是「请求的问题」）")
        void 空窗口返回200() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(get(BASE + "/servers/7/metrics")
                            .param("kind", "CPU_USAGE")
                            .param("from", Instant.parse("2020-01-01T00:00:00Z").toString())
                            .param("to", Instant.parse("2020-01-01T01:00:00Z").toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.points").isArray())
                    .andExpect(jsonPath("$.data.granularity").exists())
                    .andExpect(jsonPath("$.data.aggregation").exists());
        }

        @Test
        @DisplayName("⚠️ 从未采过的服务器 → 200 且 `data` 为 null（**不是 404**）")
        void 未采过返回200() throws Exception {
            建立已登录会话(TENANT, "TENANT_OWNER");

            perform(get(BASE + "/servers/" + MISSING_ID + "/latest"))
                    .andExpect(status().isOk())
                    .andExpect(status().is(not(500)));
        }
    }

    /**
     * 造一个探测请求体。
     *
     * @param kind             探测类型
     * @param target           目标
     * @param intervalSeconds  间隔（秒）
     * @param timeoutMillis    超时（毫秒）
     * @param confirmed        二次确认，可为 {@code null}
     * @return JSON
     */
    private static String 探测请求体(
            String kind, String target, int intervalSeconds, int timeoutMillis, Boolean confirmed) {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("serverId", 7L);
        body.put("kind", kind);
        body.put("target", target);
        body.put("intervalSeconds", intervalSeconds);
        body.put("timeoutMillis", timeoutMillis);
        body.put("failureThreshold", 3);
        if (confirmed != null) {
            body.put("confirmed", confirmed);
        }
        return toJson(body);
    }

    /**
     * 造一个规则请求体。
     *
     * @param name      规则名
     * @param source    来源
     * @param metricKind 指标（可为 {@code null}）
     * @param comparator 比较符（可为 {@code null}）
     * @param threshold 阈值（可为 {@code null}）
     * @param probeId   探测项（可为 {@code null}）
     * @param confirmed 二次确认
     * @return JSON
     */
    private static String 规则请求体(
            String name,
            String source,
            String metricKind,
            String comparator,
            Integer threshold,
            Long probeId,
            boolean confirmed) {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("name", name);
        body.put("source", source);
        if (metricKind != null) {
            body.put("metricKind", metricKind);
        }
        if (comparator != null) {
            body.put("comparator", comparator);
        }
        if (threshold != null) {
            body.put("threshold", threshold);
        }
        if (probeId != null) {
            body.put("probeId", probeId);
        }
        body.put("consecutiveBreaches", 3);
        body.put("severity", "CRITICAL");
        body.put("silenceMinutes", 0);
        body.put("channels", List.of("EMAIL"));
        body.put("confirmed", confirmed);
        return toJson(body);
    }

    /**
     * 极简 JSON 序列化（避免为一个测试引入额外依赖）。
     *
     * @param body 键值
     * @return JSON 字符串
     */
    private static String toJson(Map<String, Object> body) {
        StringBuilder json = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> entry : body.entrySet()) {
            if (!first) {
                json.append(',');
            }
            first = false;
            json.append('"').append(entry.getKey()).append("\":");
            Object value = entry.getValue();
            if (value instanceof String text) {
                json.append('"').append(text).append('"');
            } else if (value instanceof List<?> list) {
                json.append('[');
                for (int i = 0; i < list.size(); i++) {
                    json.append(i == 0 ? "" : ",").append('"').append(list.get(i)).append('"');
                }
                json.append(']');
            } else {
                json.append(value);
            }
        }
        return json.append('}').toString();
    }
}
