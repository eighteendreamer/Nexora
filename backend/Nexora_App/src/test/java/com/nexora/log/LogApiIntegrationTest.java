package com.nexora.log;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nexora.AuthenticatedApiIntegrationTest;
import com.nexora.core.tenant.TenantContext;
import com.nexora.log.domain.model.LogLine;
import com.nexora.log.domain.model.LogStream;
import com.nexora.log.domain.port.LogIngestPort;
import com.nexora.log.domain.repository.LogSourceRepository;
import com.nexora.log.domain.model.LogSource;
import com.nexora.log.domain.model.LogPath;
import com.nexora.log.domain.model.SourceKind;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/**
 * M13 API 层集成测试（{@code 09-test-plan.md} §4.6 —— 14 个错误码 + 428 + 非 500）。
 *
 * <h2>⚠️ 三个「端到端只有这里有」的落点</h2>
 * <ol>
 *   <li><strong>权限真的接线了</strong>（「交付了但不可用」的独立缺陷 —— {@code MEMORY.md} 2.19：
 *       端点被拦截器 403 而单测全绿）；</li>
 *   <li><strong>检索真的打到 Loki</strong>（真容器 + 真 push → query 回来）；</li>
 *   <li><strong>「结果不是错误」</strong>：collect 对不存在的服务器 → 200 + {@code success:false}。</li>
 * </ol>
 */
@DisplayName("M13 API 层集成测试（09-test-plan §4.6）")
class LogApiIntegrationTest extends AuthenticatedApiIntegrationTest {

    /** 测试租户。 */
    private static final long TENANT = 9_941_101L;

    /** 第二个租户（跨租户用例）。 */
    private static final long OTHER_TENANT = 9_941_102L;

    /** 一个必定不存在的服务器（验证 SERVER_GONE —— 不需要真 SSH）。 */
    private static final long MISSING_SERVER = 999_999_888L;

    private static final String BASE = "/api/v1/log";

    @Autowired
    private LogIngestPort ingestPort;

    @Autowired
    private LogSourceRepository sourceRepository;

    @Autowired
    private JdbcTemplate jdbc;

    /** ⚠️ 配置覆盖用例（801）需要**手动失效缓存**——直插 SQL 绕过了 M04 的失效链路。 */
    @Autowired
    private StringRedisTemplate redisTemplate;

    @BeforeEach
    void 设置租户上下文() {
        TenantContext.set(String.valueOf(TENANT));
    }

    @AfterEach
    void 清理() {
        TenantContext.clear();
        for (long tenant : new long[] {TENANT, OTHER_TENANT}) {
            jdbc.update("DELETE FROM observability.log_alert WHERE tenant_id = ?", tenant);
            jdbc.update("DELETE FROM observability.log_rule WHERE tenant_id = ?", tenant);
            jdbc.update("DELETE FROM observability.log_source_cursor WHERE tenant_id = ?", tenant);
            jdbc.update("DELETE FROM observability.log_source WHERE tenant_id = ?", tenant);
        }
        // ⚠️ 801 的配置覆盖：行与缓存都要清 —— 缓存不清会让下一个用例读到残留覆盖（假红/假绿）
        for (String key : new String[] {
            "nexora.log.retention-days", "nexora.log.query.max-span-hours"
        }) {
            jdbc.update(
                    "DELETE FROM core.sys_config WHERE tenant_id IN (?, ?) AND config_key = ?",
                    TENANT, OTHER_TENANT, key);
            redisTemplate.delete(配置缓存键(TENANT, key));
            redisTemplate.delete(配置缓存键(OTHER_TENANT, key));
        }
    }

    /** 建一个已登录的租户所有者会话。 */
    private void 以所有者登录() throws Exception {
        建立已登录会话(TENANT, "TENANT_OWNER");
    }

    /** 新建源的请求体。 */
    private static String 源请求体(String name, long serverId) {
        return """
                {"serverId": %d, "name": "%s", "kind": "FILE",
                 "logPath": "/var/log/nginx/access.log",
                 "intervalSeconds": 60, "confirmed": true}
                """.formatted(serverId, name);
    }

    /** 直插一个源（避开接口 —— 给检索 / 规则的用例做夹具）。 */
    private LogSource 直插源(String name) {
        LogSource source = new LogSource(TENANT, MISSING_SERVER, name, SourceKind.FILE,
                null, new LogPath("/var/log/nginx/access.log"), null, 60, "tester",
                Instant.now());
        return sourceRepository.insert(source);
    }

    /**
     * M04 配置缓存键 —— 与 {@code SysCacheKeys.config} 的
     * 「{@code nexora:sys:config:<tenant>:<key>}」一致。
     *
     * <p>⚠️ 若这个格式变了，801 会因「读到旧值」而红 —— 那正是我们想要的信号。
     */
    private static String 配置缓存键(long tenant, String key) {
        return "nexora:sys:config:" + tenant + ":" + key;
    }

    /**
     * 写一条租户配置覆盖：**直插 SQL + 手动失效缓存**。
     *
     * <p>⚠️ 与 M12 {@code MonitorApiIntegrationTest} 同款手法：真实写路径由
     * {@code SysCacheInvalidationListener} 失效，直插**绕过了它**——不手动删缓存，
     * 读到的是「缺」（{@code putAbsent} 连缺都缓存）或旧值。
     */
    private void 写日志配置(String key, String value) {
        jdbc.update("INSERT INTO core.sys_config (tenant_id, config_key, config_value, value_type) "
                        + "VALUES (?, ?, ?, 'NUMBER') "
                        + "ON CONFLICT (tenant_id, config_key) "
                        + "DO UPDATE SET config_value = EXCLUDED.config_value",
                TENANT, key, value);
        redisTemplate.delete(配置缓存键(TENANT, key));
    }

    @Nested
    @DisplayName("§4.6 鉴权与权限（权限真的接线了）")
    class 鉴权与权限 {

        @Test
        @DisplayName("⚠️ 不带令牌 → 401")
        void 未登录为401() throws Exception {
            mockMvc.perform(get(BASE + "/sources")).andExpect(status().isUnauthorized());
            mockMvc.perform(get(BASE + "/limits")).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("⚠️ 普通成员（只有 log:view）能读 → 200；写全部 403")
        void 成员只读() throws Exception {
            建立已登录会话(TENANT, "TENANT_MEMBER");

            perform(get(BASE + "/sources")).andExpect(status().isOk());
            perform(get(BASE + "/rules")).andExpect(status().isOk());
            perform(get(BASE + "/limits")).andExpect(status().isOk());

            // 写：普通成员没有 log:source:manage / log:rule:manage → 403
            perform(post(BASE + "/sources")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(源请求体("member-write", MISSING_SERVER)))
                    .andExpect(status().isForbidden());
            perform(post(BASE + "/rules")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "x", "sourceId": 1, "conditionKind": "VOLUME",
                             "confirmed": true}
                            """))
                    .andExpect(status().isForbidden());
            perform(post(BASE + "/sources/1/collect")).andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("⚠️ 跨租户：别人的源 → 404（不泄漏存在性）")
        void 跨租户404() throws Exception {
            以所有者登录();
            ResultActions created = perform(post(BASE + "/sources")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(源请求体("cross-tenant", MISSING_SERVER)))
                    .andExpect(status().isCreated());
            String body = created.andReturn().getResponse().getContentAsString();
            long id = com.jayway.jsonpath.JsonPath.parse(body).read("$.data.id", Long.class);

            // ⚠️ 换第二个租户的会话必须走 performAs（建立额外会话会恢复默认令牌 —— 直接
            //    用 perform 会带上【第一个租户】的令牌，用例会假绿/假红）。
            String otherToken = 建立额外会话(OTHER_TENANT, "TENANT_OWNER");
            performAs(otherToken, patch(BASE + "/sources/" + id)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "hacked", "version": 0, "confirmed": true}
                            """))
                    .andExpect(status().isNotFound());
            performAs(otherToken, post(BASE + "/sources/" + id + "/collect"))
                    .andExpect(status().isNotFound());
        }
    }

    @Nested
    @DisplayName("§4.6 状态码（源：201 / 428 / 400 / 409 / 404）")
    class 源状态码 {

        @Test
        @DisplayName("新建 → 201；缺 confirmed → 428（不是 400）")
        void 新建与428() throws Exception {
            以所有者登录();
            perform(post(BASE + "/sources")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(源请求体("status-a", MISSING_SERVER)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.kind").value("FILE"))
                    .andExpect(jsonPath("$.data.enabled").value(true));

            // 缺 confirmed → 428 CONFIRMATION_REQUIRED（平台码，不新造）
            perform(post(BASE + "/sources")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"serverId": %d, "name": "no-confirm", "kind": "FILE",
                             "logPath": "/var/log/a.log", "intervalSeconds": 60}
                            """.formatted(MISSING_SERVER)))
                    .andExpect(status().isPreconditionRequired())
                    .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
        }

        @Test
        @DisplayName("⚠️ 724：PATCH 改 kind → 400 LOG_SOURCE_KIND_IMMUTABLE（从第一天就有）")
        void 类型不可改() throws Exception {
            以所有者登录();
            LogSource source = 直插源("kind-immutable");
            perform(patch(BASE + "/sources/" + source.id())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"kind": "DOCKER", "version": 0, "confirmed": true}
                            """))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("LOG_SOURCE_KIND_IMMUTABLE"));
        }

        @Test
        @DisplayName("721/722/723：形状不匹配 400 / 目标非法 400 / 间隔越界 400")
        void 校验类() throws Exception {
            以所有者登录();
            // kind=SYSTEMD 却给 logPath（不恰好匹配）
            perform(post(BASE + "/sources").contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"serverId": %d, "name": "mismatch", "kind": "SYSTEMD",
                             "logPath": "/var/log/a.log", "intervalSeconds": 60,
                             "confirmed": true}
                            """.formatted(MISSING_SERVER)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("LOG_SOURCE_KIND_MISMATCH"));
            // unit 字符集非法（$）
            perform(post(BASE + "/sources").contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"serverId": %d, "name": "bad-unit", "kind": "SYSTEMD",
                             "unitName": "a$b", "intervalSeconds": 60, "confirmed": true}
                            """.formatted(MISSING_SERVER)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("LOG_SOURCE_TARGET_INVALID"));
            // 间隔越界
            perform(post(BASE + "/sources").contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"serverId": %d, "name": "bad-interval", "kind": "FILE",
                             "logPath": "/var/log/a.log", "intervalSeconds": 5,
                             "confirmed": true}
                            """.formatted(MISSING_SERVER)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("LOG_SOURCE_INTERVAL_INVALID"));
        }

        @Test
        @DisplayName("720：同服务器重名 → 409 LOG_SOURCE_NAME_DUPLICATE")
        void 重名409() throws Exception {
            以所有者登录();
            直插源("dup-api");
            perform(post(BASE + "/sources").contentType(MediaType.APPLICATION_JSON)
                    .content(源请求体("dup-api", MISSING_SERVER)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("LOG_SOURCE_NAME_DUPLICATE"));
        }

        @Test
        @DisplayName("718/730：源不存在 → 404；collect 对【不存在的服务器】→ 200 + SERVER_GONE")
        void collect是结果() throws Exception {
            以所有者登录();
            perform(post(BASE + "/sources/99999999/collect")).andExpect(status().isNotFound());

            LogSource source = 直插源("collect-gone");
            perform(post(BASE + "/sources/" + source.id() + "/collect"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.success").value(false))
                    .andExpect(jsonPath("$.data.failureKind").value("SERVER_GONE"));
        }
    }

    @Nested
    @DisplayName("§4.6 状态码（规则）")
    class 规则状态码 {

        @Test
        @DisplayName("724–726：条件不匹配 / 正则编不过 / 渠道重复 → 400")
        void 校验类() throws Exception {
            以所有者登录();
            LogSource source = 直插源("rule-api");
            // VOLUME 带 pattern
            perform(post(BASE + "/rules").contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "r-mis", "sourceId": %d, "conditionKind": "VOLUME",
                             "pattern": "x", "channels": ["email"], "confirmed": true}
                            """.formatted(source.id())))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("LOG_RULE_CONDITION_MISMATCH"));
            // 正则编不过
            perform(post(BASE + "/rules").contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "r-re", "sourceId": %d, "conditionKind": "REGEX",
                             "pattern": "([unclosed", "channels": ["email"], "confirmed": true}
                            """.formatted(source.id())))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("LOG_RULE_PATTERN_INVALID"));
            // 渠道重复
            perform(post(BASE + "/rules").contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "r-ch", "sourceId": %d, "conditionKind": "VOLUME",
                             "channels": ["email", "email"], "confirmed": true}
                            """.formatted(source.id())))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("LOG_RULE_CHANNEL_INVALID"));
        }

        @Test
        @DisplayName("规则指向不存在的源 → 404 LOG_SOURCE_NOT_FOUND（软引用由服务层把关）")
        void 源不存在() throws Exception {
            以所有者登录();
            perform(post(BASE + "/rules").contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "r-nosrc", "sourceId": 99999999, "conditionKind": "VOLUME",
                             "channels": ["email"], "confirmed": true}
                            """))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("LOG_SOURCE_NOT_FOUND"));
        }

        @Test
        @DisplayName("728：PATCH 缺 version → 400；过期 version → 409")
        void 乐观锁() throws Exception {
            以所有者登录();
            LogSource source = 直插源("rule-lock");
            ResultActions created = perform(post(BASE + "/rules")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "r-lock", "sourceId": %d, "conditionKind": "KEYWORD",
                             "pattern": "OOM", "channels": ["email"], "confirmed": true}
                            """.formatted(source.id())))
                    .andExpect(status().isCreated());
            long id = com.jayway.jsonpath.JsonPath.parse(
                    created.andReturn().getResponse().getContentAsString())
                    .read("$.data.id", Long.class);

            perform(patch(BASE + "/rules/" + id).contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"enabled": false, "confirmed": true}
                            """))
                    .andExpect(status().isBadRequest());
            perform(patch(BASE + "/rules/" + id).contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"enabled": false, "version": 99, "confirmed": true}
                            """))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("LOG_VERSION_CONFLICT"));
        }
    }

    @Nested
    @DisplayName("§4.6 检索（真 Loki 闭环 + 上限 + 参数校验）")
    class 检索 {

        @Test
        @DisplayName("690：push 真行 → 检索拿回来（sourceName 由服务端补齐）")
        void 真Loki闭环() throws Exception {
            以所有者登录();
            LogSource source = 直插源("search-loop");
            Instant ts = Instant.now().minusSeconds(120);
            ingestPort.push(TENANT, List.of(new LogStream(
                    Map.of("server_id", String.valueOf(MISSING_SERVER),
                            "source_id", String.valueOf(source.id()),
                            "kind", "FILE"),
                    List.of(new LogLine(ts, "hello from m13 integration", source.id())))));

            perform(get(BASE + "/search")
                    .param("sourceId", String.valueOf(source.id()))
                    .param("keyword", "hello from m13 integration")
                    .param("from", Instant.now().minusSeconds(600).toString())
                    .param("to", Instant.now().toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.lines[0].line").value("hello from m13 integration"))
                    .andExpect(jsonPath("$.data.lines[0].sourceName").value("search-loop"));
        }

        @Test
        @DisplayName("694：没有匹配 → 200 + 空数组（不是 404）")
        void 空结果() throws Exception {
            以所有者登录();
            perform(get(BASE + "/search")
                    .param("keyword", "definitely-no-such-line-" + System.nanoTime())
                    .param("from", Instant.now().minusSeconds(600).toString())
                    .param("to", Instant.now().toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.lines").isEmpty())
                    .andExpect(jsonPath("$.data.hasMore").value(false));
        }

        @Test
        @DisplayName("727：from 格式非法 / 超跨度 → 400 LOG_QUERY_INVALID（不是 500）")
        void 参数非法() throws Exception {
            以所有者登录();
            perform(get(BASE + "/search")
                    .param("from", "not-a-time")
                    .param("to", Instant.now().toString()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("LOG_QUERY_INVALID"));
            perform(get(BASE + "/search")
                    .param("from", Instant.now().minusSeconds(60L * 60 * 24 * 30).toString())
                    .param("to", Instant.now().toString()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("LOG_QUERY_INVALID"));
        }

        @Test
        @DisplayName("731：limits → 200 + 三字段（前端不硬编码）")
        void 上限端点() throws Exception {
            以所有者登录();
            perform(get(BASE + "/limits"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.retentionDays").value(30))
                    .andExpect(jsonPath("$.data.maxSpanHours").value(168))
                    .andExpect(jsonPath("$.data.maxLimit").value(1000));
        }

        @Test
        @DisplayName("⚠️ 801（实现期补）：M04 租户配置覆盖 → limits 读到（「M13 真的读 M04」的回归守卫）")
        void 配置覆盖生效() throws Exception {
            // ⚠️⚠️ 顺序是被实测钉住的（2026-10-13 踩坑，P0 级）：**写入必须发生在【任何请求】之前**，
            //    即「写 → 登录 → 请求」——与 M12 的 cAdvisor 用例（Nexora_Monitor/
            //    MonitorApiIntegrationTest §2.6）完全同款。
            //    先发一次请求（哪怕只是读默认值）再直插写入的版本，最终的请求会读不到覆盖
            //    （`facade.findInt` 返回空；同 JVM 对照实验：M12 的类过、本类的失败版本不过）。
            //    机制未完全查明（疑与 MockMvc 请求路径对测试事务连接的影响有关），
            //    但有效顺序已两次复现。缺省值（30/168）由 731 单独覆盖，此处不再前置断言。
            //
            // ① 写两条租户覆盖（直插 + 手动失效缓存，见 写日志配置 的注释）—— 先于一切请求
            写日志配置("nexora.log.retention-days", "10");
            写日志配置("nexora.log.query.max-span-hours", "48");
            // ② 登录（真实登录接口）
            以所有者登录();
            // ③ 覆盖生效 —— 2026-10-13 先以手工 HTTP 全链实测（PUT → limits → DELETE 回落），
            //    本用例把它固定成永久守卫：LogSettings 若不再走 M04（或缓存失效断了）→ 红
            perform(get(BASE + "/limits"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.retentionDays").value(10))
                    .andExpect(jsonPath("$.data.maxSpanHours").value(48));
        }

        @Test
        @DisplayName("⚠️ 732：异常路径断言「不是 500」")
        void 异常不是500() throws Exception {
            以所有者登录();
            // 不存在的 sourceId（合法数字）→ 空结果 200（不是 500）
            perform(get(BASE + "/search")
                    .param("sourceId", "99999999")
                    .param("from", Instant.now().minusSeconds(600).toString())
                    .param("to", Instant.now().toString()))
                    .andExpect(status().isOk());
        }
    }
}
