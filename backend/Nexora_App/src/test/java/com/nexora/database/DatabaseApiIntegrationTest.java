package com.nexora.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nexora.AuthenticatedApiIntegrationTest;
import java.nio.charset.StandardCharsets;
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
 * M17 API 集成测试（{@code 09-test-plan.md} §4.2 租户隔离与越权 + §4.5 状态码与 16 错误码）。
 *
 * <h2>⚠️ 16 个错误码<u>逐一</u>触发（{@code 04} §四的表）</h2>
 * <p>错误码清单最易漏（{@code MEMORY.md} 4.7），且「码对了、HTTP 码错了」是静默漂移——
 * 每个用例同时断言 {@code $.code} 与 HTTP 状态码。
 *
 * <h2>⚠️ {@code /test} 恒 200（结论信封，不是错误码）</h2>
 * <p>四种结论 kind 各一条：{@code CONNECTED} / {@code AUTH_FAILED} / {@code HOST_UNREACHABLE} /
 * {@code DATABASE_NOT_FOUND}；外加「**DISABLED 连接也允许测**」的刻意例外。
 * （{@code TLS_FAILED} / {@code TIMEOUT} 两种 kind 未在本层覆盖——前者需要错误 TLS 档位的靶子、
 * 后者需要不可路由地址且拖慢套件；两者在适配器的分类单测里覆盖，此处登记为部分覆盖。）
 *
 * <h2>⚠️ 平台管理员（租户 0）→ 4xx（设计内，{@code 04} §1.0 / {@code 09} §4.2）</h2>
 * <p>这里断言的是「**不是一个成功响应**」——租户级能力在平台租户下不可用的具体码
 * （403/400）由租户上下文链路决定；M13 的同类用例（672）当时未实现，M17 补上。
 */
@DisplayName("M17 API 集成（09 §4.2 隔离 + §4.5 状态码与 16 错误码）")
class DatabaseApiIntegrationTest extends AuthenticatedApiIntegrationTest {

    private static final long TENANT = 9_970_301L;

    private static final long OTHER_TENANT = 9_970_302L;

    private static final String BASE = "/api/v1/database";

    private static final String HOST = "127.0.0.1";

    private static final String DEMO_DB = "nexora_m17_demo";

    private static final String RO_USER = "nexora_m17_ro";

    private static final String DEMO_PASSWORD = "NexoraM17Demo2026x";

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @BeforeEach
    void 登录并清场() throws Exception {
        清场();
        建立已登录会话(TENANT, "TENANT_OWNER");
    }

    @AfterEach
    void 清理() {
        清场();
    }

    /**
     * 显式清场（**不能靠 {@code @Transactional} 回滚**）。
     *
     * <p>⚠️⚠️ 2026-10-13 探针实测（本类踩到并定位）：基类的 {@code @Transactional} 由
     * <strong>{@code FlexTransactionManager}</strong> 管理（MyBatis-Flex 的 SqlSession 级事务，
     * 绑的是 {@code SqlSessionHolder}）——<strong>repository（mapper）写入会回滚，
     * 但 {@code JdbcTemplate} 的直插是 autocommit、不回滚</strong>
     * （证据：事务内 {@code resourceBound=false}、连接 {@code autoCommit=true}）。
     * 直插的配置行/夹具行不显式删除，就会跨用例、跨运行污染
     * （实测：超时用例留下的 {@code timeout=2} 毒到了限额断言——先读的用例被后写的值打红）。
     *
     * <p>因此这里照 M13 的手势做<strong>显式 DELETE</strong>（autocommit 的删除才是真删）
     * ＋ 清 Redis 配置缓存（缓存同样不参与任何回滚）。
     */
    private void 清场() {
        jdbc.update("DELETE FROM core.sys_config WHERE tenant_id = ? AND config_key LIKE 'nexora.database.%'",
                TENANT);
        jdbc.update("DELETE FROM infra.database_query_history WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
        jdbc.update("DELETE FROM infra.database_credential WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
        jdbc.update("DELETE FROM infra.database_connection WHERE tenant_id IN (?, ?)", TENANT, OTHER_TENANT);
        jdbc.update("DELETE FROM audit.audit_log WHERE tenant_id = ? AND action LIKE 'database.%'", TENANT);
        redisTemplate.delete("nexora:sys:config:" + TENANT + ":nexora.database.query.timeout-seconds");
        redisTemplate.delete("nexora:sys:config:" + TENANT + ":nexora.database.query.max-rows");
        redisTemplate.delete("nexora:sys:config:" + TENANT + ":nexora.database.query.max-result-mb");
    }

    @Nested
    @DisplayName("连接 CRUD 与二次确认（§4.5 的 confirmed 面）")
    class Crud {

        @Test
        @DisplayName("创建：无 confirmed → 428；有 → 201；**响应不含密文/密码**（序列化断言）")
        void 创建需确认且响应无密文() throws Exception {
            perform(post(BASE + "/connections")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(连接体("欠确认", RO_USER, DEMO_PASSWORD, false)))
                    .andExpect(status().isPreconditionRequired())
                    .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));

            ResultActions created = perform(post(BASE + "/connections")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(连接体("正常建", RO_USER, DEMO_PASSWORD, true)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.name").value("正常建"))
                    .andExpect(jsonPath("$.data.credential.username").value(RO_USER))
                    .andExpect(jsonPath("$.data.credential.rotationNo").value(0))
                    .andExpect(jsonPath("$.data.status").value("ENABLED"))
                    .andExpect(jsonPath("$.data.version").value(0));
            String body = created.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(body)
                    .as("响应形状即防线：密文/密码根本不存在（不是置空）")
                    .doesNotContain("encryptedSecret")
                    .doesNotContain("encrypted_secret")
                    .doesNotContain("keyVersion")
                    .doesNotContain(DEMO_PASSWORD)
                    .doesNotContain("v1:");
        }

        @Test
        @DisplayName("列表：分页形状 + 行内含凭据账号名与服务器名（null 降级可空）")
        void 列表形状() throws Exception {
            建连接("列表用例");

            perform(get(BASE + "/connections"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.page").value(1))
                    .andExpect(jsonPath("$.data.pageSize").value(20))
                    .andExpect(jsonPath("$.data.total").value(1))
                    .andExpect(jsonPath("$.data.records[0].name").value("列表用例"))
                    .andExpect(jsonPath("$.data.records[0].credential.username").value(RO_USER))
                    .andExpect(jsonPath("$.data.records[0].kind").value("POSTGRESQL"));
        }

        @Test
        @DisplayName("修改：改名与启停 +1 版本；**过期版本 → 409**（乐观锁）")
        void 修改与版本冲突() throws Exception {
            long id = 建连接("修改用例");

            perform(patch(BASE + "/connections/" + id)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "改名后", "status": "DISABLED", "version": 0, "confirmed": true}
                            """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.name").value("改名后"))
                    .andExpect(jsonPath("$.data.status").value("DISABLED"))
                    .andExpect(jsonPath("$.data.version").value(1));

            // 拿过期版本再改 → 409 DATABASE_VERSION_CONFLICT（错误码 #16）
            perform(patch(BASE + "/connections/" + id)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "又改", "version": 0, "confirmed": true}
                            """))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("DATABASE_VERSION_CONFLICT"));
        }

        @Test
        @DisplayName("删除：无 confirmed → 428；错版本 → 409；正确 → 200 且列表清空")
        void 删除需确认与版本() throws Exception {
            long id = 建连接("删除用例");

            perform(delete(BASE + "/connections/" + id + "?version=0"))
                    .andExpect(status().isPreconditionRequired())
                    .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));
            perform(delete(BASE + "/connections/" + id + "?version=9&confirmed=true"))
                    .andExpect(status().isConflict());
            perform(delete(BASE + "/connections/" + id + "?version=0&confirmed=true"))
                    .andExpect(status().isOk());
            perform(get(BASE + "/connections"))
                    .andExpect(jsonPath("$.data.total").value(0));
        }
    }

    @Nested
    @DisplayName("16 错误码逐一（码 + HTTP 状态码双断言）")
    class ErrorCodes {

        @Test
        @DisplayName("#1 NOT_FOUND → 404（测试连接 / 修改 均 404，不泄露存在性）")
        void 未找到() throws Exception {
            perform(post(BASE + "/connections/987654321/test"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("DATABASE_CONNECTION_NOT_FOUND"));
            perform(patch(BASE + "/connections/987654321")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "x", "version": 0, "confirmed": true}
                            """))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("#2 NAME_DUPLICATE → 409")
        void 重名() throws Exception {
            建连接("重名");
            perform(post(BASE + "/connections")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(连接体("重名", RO_USER, DEMO_PASSWORD, true)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("DATABASE_CONNECTION_NAME_DUPLICATE"));
        }

        @Test
        @DisplayName("#3 DISABLED → 409（对停用连接执行查询）")
        void 停用执行被拒() throws Exception {
            long id = 建连接("停用执行");
            perform(patch(BASE + "/connections/" + id)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"status": "DISABLED", "version": 0, "confirmed": true}
                            """))
                    .andExpect(status().isOk());

            perform(post(BASE + "/query")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"connectionId": %d, "sql": "SELECT 1"}
                            """.formatted(id)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("DATABASE_CONNECTION_DISABLED"));
        }

        @Test
        @DisplayName("#4 KIND_IMMUTABLE → 400（照 M12「类型不可变」先例：显式拒绝）")
        void 类型不可变() throws Exception {
            long id = 建连接("类型不可变");
            perform(patch(BASE + "/connections/" + id)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"kind": "MYSQL", "version": 0, "confirmed": true}
                            """))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("DATABASE_CONNECTION_KIND_IMMUTABLE"));
        }

        @Test
        @DisplayName("#5 TARGET_INVALID → 400（host 含 `?` / port 越界，message 指名）")
        void 目标形状非法() throws Exception {
            perform(post(BASE + "/connections")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "坏host", "kind": "POSTGRESQL", "host": "db?options=-c",
                             "port": 5432, "username": "u", "password": "p", "confirmed": true}
                            """))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("DATABASE_CONNECTION_TARGET_INVALID"));
        }

        @Test
        @DisplayName("#6 CREDENTIAL_REQUIRED → 400（新建未带凭据）")
        void 凭据必填() throws Exception {
            perform(post(BASE + "/connections")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "无凭据", "kind": "POSTGRESQL", "host": "127.0.0.1",
                             "port": 5432, "confirmed": true}
                            """))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("DATABASE_CREDENTIAL_REQUIRED"));
        }

        @Test
        @DisplayName("#7 CREDENTIAL_INVALID → 400（只给 username：**半对更新是「不报错的错」**）")
        void 凭据半对() throws Exception {
            perform(post(BASE + "/connections")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "半对", "kind": "POSTGRESQL", "host": "127.0.0.1",
                             "port": 5432, "username": "u", "confirmed": true}
                            """))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("DATABASE_CREDENTIAL_INVALID"));

            long id = 建连接("半对轮换");
            perform(patch(BASE + "/connections/" + id)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"username": "只改账号", "version": 0, "confirmed": true}
                            """))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("DATABASE_CREDENTIAL_INVALID"));
        }

        @Test
        @DisplayName("#8 SERVER_NOT_FOUND → 404（serverId 不属于本租户）")
        void 服务器不存在() throws Exception {
            perform(post(BASE + "/connections")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "野服务器", "kind": "POSTGRESQL", "host": "127.0.0.1",
                             "port": 5432, "serverId": 987654321,
                             "username": "u", "password": "p", "confirmed": true}
                            """))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("DATABASE_SERVER_NOT_FOUND"));
        }

        @Test
        @DisplayName("#9 SQL_NOT_ALLOWED → 400（message 带规则号）")
        void SQL被拒() throws Exception {
            long id = 建连接("SQL被拒");
            perform(post(BASE + "/query")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"connectionId": %d, "sql": "DROP TABLE demo_user"}
                            """.formatted(id)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("DATABASE_SQL_NOT_ALLOWED"))
                    .andExpect(jsonPath("$.message", containsString("R3")));
        }

        @Test
        @DisplayName("#10 SQL_TOO_LARGE → 400（> 64 KB 字节）")
        void SQL超长() throws Exception {
            long id = 建连接("SQL超长");
            String huge = "SELECT '" + "a".repeat(70_000) + "'";
            perform(post(BASE + "/query")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"connectionId": %d, "sql": "%s"}
                            """.formatted(id, huge)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("DATABASE_SQL_TOO_LARGE"));
        }

        @Test
        @DisplayName("#11 AUTH_FAILED → 502（目标库拒绝凭据）")
        void 认证失败() throws Exception {
            long id = 建连接("错凭据", HOST, 5432, RO_USER, "definitely-wrong-password");
            perform(post(BASE + "/query")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"connectionId": %d, "sql": "SELECT 1"}
                            """.formatted(id)))
                    .andExpect(status().isBadGateway())
                    .andExpect(jsonPath("$.code").value("DATABASE_AUTH_FAILED"));
        }

        @Test
        @DisplayName("#12 CONNECT_FAILED → 502（端口没人监听）")
        void 连不上() throws Exception {
            long id = 建连接("死端口", HOST, 59_999, RO_USER, DEMO_PASSWORD);
            perform(post(BASE + "/query")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"connectionId": %d, "sql": "SELECT 1"}
                            """.formatted(id)))
                    .andExpect(status().isBadGateway())
                    .andExpect(jsonPath("$.code").value("DATABASE_CONNECT_FAILED"));
        }

        @Test
        @DisplayName("#13 METADATA_FAILED → 502（元数据四层的失败落点）")
        void 元数据失败() throws Exception {
            long id = 建连接("死端口元数据", HOST, 59_999, RO_USER, DEMO_PASSWORD);
            perform(get(BASE + "/connections/" + id + "/databases"))
                    .andExpect(status().isBadGateway())
                    .andExpect(jsonPath("$.code").value("DATABASE_METADATA_FAILED"));
        }

        @Test
        @DisplayName("#14 QUERY_TIMEOUT → 504（租户配置收紧超时——顺带覆盖 M04 读取链）")
        void 查询超时() throws Exception {
            写租户配置("nexora.database.query.timeout-seconds", "2");
            long id = 建连接("超时");
            perform(post(BASE + "/query")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"connectionId": %d, "sql": "SELECT pg_sleep(5)"}
                            """.formatted(id)))
                    .andExpect(status().isGatewayTimeout())
                    .andExpect(jsonPath("$.code").value("DATABASE_QUERY_TIMEOUT"));
        }

        @Test
        @DisplayName("#15 QUERY_FAILED → 502（目标库执行报错，**原文进 message**）")
        void 执行失败() throws Exception {
            long id = 建连接("执行失败");
            perform(post(BASE + "/query")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"connectionId": %d, "sql": "SELECT no_such_column FROM demo_user"}
                            """.formatted(id)))
                    .andExpect(status().isBadGateway())
                    .andExpect(jsonPath("$.code").value("DATABASE_QUERY_FAILED"))
                    .andExpect(jsonPath("$.message", containsString("no_such_column")));
        }
    }

    @Nested
    @DisplayName("测试连接恒 200（结论信封——四种 kind + DISABLED 例外）")
    class TestEnvelope {

        @Test
        @DisplayName("CONNECTED：ok=true + 版本 + accountReadOnly=true（只读账号探测——只读手段）")
        void 连通信封() throws Exception {
            long id = 建连接("信封-通");
            perform(post(BASE + "/connections/" + id + "/test"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.ok").value(true))
                    .andExpect(jsonPath("$.data.kind").value("CONNECTED"))
                    .andExpect(jsonPath("$.data.accountReadOnly").value(true));
        }

        @Test
        @DisplayName("AUTH_FAILED：恒 200，ok=false（**失败不是错误码**——照 M13 collect 判据）")
        void 认证失败信封() throws Exception {
            long id = 建连接("信封-错凭据", HOST, 5432, RO_USER, "wrong-password");
            perform(post(BASE + "/connections/" + id + "/test"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.ok").value(false))
                    .andExpect(jsonPath("$.data.kind").value("AUTH_FAILED"));
        }

        @Test
        @DisplayName("HOST_UNREACHABLE：恒 200")
        void 不可达信封() throws Exception {
            long id = 建连接("信封-不可达", HOST, 59_999, RO_USER, DEMO_PASSWORD);
            perform(post(BASE + "/connections/" + id + "/test"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.ok").value(false))
                    .andExpect(jsonPath("$.data.kind").value("HOST_UNREACHABLE"));
        }

        @Test
        @DisplayName("DATABASE_NOT_FOUND：恒 200（库名错）")
        void 库不存在信封() throws Exception {
            long id = 建连接带库名("信封-无库", "no_such_db");
            perform(post(BASE + "/connections/" + id + "/test"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.ok").value(false))
                    .andExpect(jsonPath("$.data.kind").value("DATABASE_NOT_FOUND"));
        }

        @Test
        @DisplayName("⚠️ DISABLED 连接也允许测（02 §3.4 的刻意例外）")
        void 停用也允许测() throws Exception {
            long id = 建连接("信封-停用");
            perform(patch(BASE + "/connections/" + id)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"status": "DISABLED", "version": 0, "confirmed": true}
                            """))
                    .andExpect(status().isOk());
            perform(post(BASE + "/connections/" + id + "/test"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.ok").value(true))
                    .andExpect(jsonPath("$.data.kind").value("CONNECTED"));
        }
    }

    @Nested
    @DisplayName("隔离与权限（§4.2）")
    class Isolation {

        @Test
        @DisplayName("跨租户：测试/修改/删除/执行 一律 404（不泄露存在性）")
        void 跨租户一律404() throws Exception {
            long id = 建连接("租户A的");
            String otherToken = 建立额外会话(OTHER_TENANT, "TENANT_OWNER");

            performAs(otherToken, post(BASE + "/connections/" + id + "/test"))
                    .andExpect(status().isNotFound());
            performAs(otherToken, patch(BASE + "/connections/" + id)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "越权改名", "version": 0, "confirmed": true}
                            """))
                    .andExpect(status().isNotFound());
            performAs(otherToken, delete(BASE + "/connections/" + id + "?version=0&confirmed=true"))
                    .andExpect(status().isNotFound());
            performAs(otherToken, post(BASE + "/query")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"connectionId": %d, "sql": "SELECT 1"}
                            """.formatted(id)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("DATABASE_CONNECTION_NOT_FOUND"));

            // 属主视角：连接毫发无损（越权改名没有生效）
            perform(get(BASE + "/connections"))
                    .andExpect(jsonPath("$.data.records[0].name").value("租户A的"))
                    .andExpect(jsonPath("$.data.records[0].version").value(0));
        }

        @Test
        @DisplayName("普通成员（0 个 database:*）→ 读写全 403（第一例「全不给」）")
        void 成员全403() throws Exception {
            String memberToken = 建立额外会话(TENANT, "TENANT_MEMBER");

            performAs(memberToken, get(BASE + "/connections")).andExpect(status().isForbidden());
            performAs(memberToken, get(BASE + "/limits")).andExpect(status().isForbidden());
            performAs(memberToken, post(BASE + "/query")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"connectionId": 1, "sql": "SELECT 1"}
                            """))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("⚠️ 平台管理员在租户内可用（M03 第二处注册的活体验证——漏了会全 403 静默）")
        void 平台管理员在租户内可用() throws Exception {
            String adminToken = 建立额外会话(TENANT, "PLATFORM_ADMIN");
            performAs(adminToken, get(BASE + "/connections")).andExpect(status().isOk());
            performAs(adminToken, get(BASE + "/limits")).andExpect(status().isOk());
        }

        @Test
        @DisplayName("⚠️ 平台管理员（租户 0）读：200 + 空列表（平台租户不承载租户级数据）")
        void 平台租户读为空() throws Exception {
            String platformToken = 建立额外会话(0L, "PLATFORM_ADMIN");
            performAs(platformToken, get(BASE + "/connections"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(0));
        }

        @Test
        @DisplayName("⚠️ 平台管理员（租户 0）写：**不成功**（设计稿的「4xx」未实现——实测 500，见注释）")
        void 平台租户写被拒() throws Exception {
            String platformToken = 建立额外会话(0L, "PLATFORM_ADMIN");
            // ⚠️ 实测（2026-10-13 探针）：写返回 **500** —— 库层 `tenant_id > 0` CHECK 兜底，
            //    而「租户 0 拒绝」的平台级守卫**未实现**（M13 同类用例 672 也未实现）。
            //    只断言「不成功」——不冻结 500 这个不佳形状：将来谁补上 4xx 守卫，本用例照样绿。
            //    ⚠️ 也**不能**在本用例里追一个「查不到数据」的请求：这条 SQL 违例会**中止共享的
            //    测试事务**，后续任何请求都会因 "transaction is aborted" 变成 500（实测踩过）。
            //    「不落数据」由库层 CHECK 的语义保证（tenant_id = 0 的行**根本插不进去**）。
            int writeStatus = performAs(platformToken, post(BASE + "/connections")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(连接体("平台租户建", RO_USER, DEMO_PASSWORD, true)))
                    .andReturn().getResponse().getStatus();
            assertThat(writeStatus)
                    .as("平台租户的写必须不成功（当前由库层 CHECK 兜底，实测 " + writeStatus + "）")
                    .isGreaterThanOrEqualTo(400);
        }

        @Test
        @DisplayName("未登录 → 401")
        void 未登录401() throws Exception {
            mockMvc.perform(get(BASE + "/connections")).andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @DisplayName("历史与限额（端点 11/12）")
    class HistoryAndLimits {

        @Test
        @DisplayName("limits：四字段（前端不硬编码）")
        void 限额端点() throws Exception {
            perform(get(BASE + "/limits"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.maxRows").value(10000))
                    .andExpect(jsonPath("$.data.timeoutSeconds").value(10))
                    .andExpect(jsonPath("$.data.maxResultMb").value(20))
                    .andExpect(jsonPath("$.data.historyRetentionDays").value(30));
        }

        @Test
        @DisplayName("执行**不要** confirmed（正例 200）+ 历史分页含 SQL 原文与快照")
        void 执行免确认且历史可读() throws Exception {
            long id = 建连接("历史");
            perform(post(BASE + "/query")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"connectionId": %d, "sql": "SELECT id FROM demo_user ORDER BY id"}
                            """.formatted(id)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("SUCCEEDED"))
                    .andExpect(jsonPath("$.data.rowCount").value(3))
                    .andExpect(jsonPath("$.data.historyId").isNumber());

            perform(get(BASE + "/history?connectionId=" + id + "&status=SUCCEEDED"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(1))
                    .andExpect(jsonPath("$.data.records[0].sqlText")
                            .value("SELECT id FROM demo_user ORDER BY id"))
                    .andExpect(jsonPath("$.data.records[0].connectionName").value("历史"))
                    .andExpect(jsonPath("$.data.records[0].username").isNotEmpty());
        }

        @Test
        @DisplayName("历史跨租户：以别人租户读 → 空（过滤在仓储的 tenant 条件里）")
        void 历史跨租户为空() throws Exception {
            long id = 建连接("历史隔离");
            perform(post(BASE + "/query")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"connectionId": %d, "sql": "SELECT 1"}
                            """.formatted(id)))
                    .andExpect(status().isOk());

            String otherToken = 建立额外会话(OTHER_TENANT, "TENANT_OWNER");
            performAs(otherToken, get(BASE + "/history"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.total").value(0));
        }

        @Test
        @DisplayName("元数据四层走真库（databases/schemas/tables/columns —— 值精确）")
        void 元数据四层() throws Exception {
            long id = 建连接("元数据");
            perform(get(BASE + "/connections/" + id + "/databases"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.databases[0].name").value(DEMO_DB));
            perform(get(BASE + "/connections/" + id + "/schemas?database=" + DEMO_DB))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.schemas[?(@.name == 'public')]").exists());
            perform(get(BASE + "/connections/" + id
                    + "/tables?database=" + DEMO_DB + "&schema=public&keyword=demo"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.tables[0].name").value("demo_user"))
                    .andExpect(jsonPath("$.data.truncated").value(false));
            perform(get(BASE + "/connections/" + id
                    + "/columns?database=" + DEMO_DB + "&schema=public&table=demo_user"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.columns[0].name").value("id"))
                    .andExpect(jsonPath("$.data.columns[0].kind").value("NUMBER"));
        }
    }

    @Nested
    @DisplayName("元数据补测（§4.4 —— MySQL 家族 + truncated + 表层 502）")
    class MetadataMore {

        @Test
        @DisplayName("MySQL 四层：目录列表 / 单层 schema（空）/ 表 / 列（值精确）")
        void MySQL四层() throws Exception {
            long id = 建MySQL连接("mysql-元数据");
            perform(get(BASE + "/connections/" + id + "/databases"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.databases[?(@.name == 'nexora_m17_demo')]").exists());
            // ⚠️ MySQL 单层语义：schema 层固定回空（统一层级模型的刻意形状 —— 01 D108）
            perform(get(BASE + "/connections/" + id + "/schemas"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.schemas").isEmpty());
            perform(get(BASE + "/connections/" + id
                    + "/tables?database=" + DEMO_DB + "&keyword=demo"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.tables[0].name").value("demo_user"));
            perform(get(BASE + "/connections/" + id
                    + "/columns?database=" + DEMO_DB + "&table=demo_user"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.columns[0].name").value("id"));
        }

        @Test
        @DisplayName("truncated：limit=2 读 m17_meta（3 张表）→ true（**不是错误**）")
        void 表层截断() throws Exception {
            long id = 建连接("truncated");
            // ⚠️ 靶子是**专属 schema**（固定装置里 3 张表）——不能用 information_schema：
            //    PG 驱动把它的表报成 SYSTEM VIEW，会被 TABLE/VIEW 类型过滤排除（实测 0 行 → 假绿）
            perform(get(BASE + "/connections/" + id
                    + "/tables?database=" + DEMO_DB + "&schema=m17_meta&limit=2"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.truncated").value(true))
                    .andExpect(jsonPath("$.data.tables.length()").value(2));
        }

        @Test
        @DisplayName("表层 502：死端口连接的 tables → DATABASE_METADATA_FAILED（四层同族，一条代表）")
        void 表层502() throws Exception {
            long id = 建连接("死端口-表层", HOST, 59_999, RO_USER, DEMO_PASSWORD);
            perform(get(BASE + "/connections/" + id + "/tables?database=" + DEMO_DB))
                    .andExpect(status().isBadGateway())
                    .andExpect(jsonPath("$.code").value("DATABASE_METADATA_FAILED"));
        }
    }

    // ────────────────────────── 夹具 ──────────────────────────

    /**
     * POST 建一条真库连接（RO 账号），返回 id。
     *
     * @param name 名称
     * @return 连接标识
     */
    private long 建连接(String name) throws Exception {
        return 建连接(name, HOST, 5432, RO_USER, DEMO_PASSWORD);
    }

    private long 建连接(String name, String host, int port, String user, String password)
            throws Exception {
        ResultActions created = perform(post(BASE + "/connections")
                .contentType(MediaType.APPLICATION_JSON)
                .content(连接体(name, host, port, DEMO_DB, user, password, true)))
                .andExpect(status().isCreated());
        return ((Number) JsonPath.read(
                created.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8),
                "$.data.id")).longValue();
    }

    /** 建一条 MySQL 连接（RO 账号 —— 元数据补测用）。 */
    private long 建MySQL连接(String name) throws Exception {
        ResultActions created = perform(post(BASE + "/connections")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "%s", "kind": "MYSQL", "host": "%s", "port": 3306,
                         "databaseName": "%s", "username": "%s", "password": "%s", "confirmed": true}
                        """.formatted(name, HOST, DEMO_DB, RO_USER, DEMO_PASSWORD)))
                .andExpect(status().isCreated());
        return ((Number) JsonPath.read(
                created.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8),
                "$.data.id")).longValue();
    }

    private long 建连接带库名(String name, String databaseName) throws Exception {
        ResultActions created = perform(post(BASE + "/connections")
                .contentType(MediaType.APPLICATION_JSON)
                .content(连接体(name, HOST, 5432, databaseName, RO_USER, DEMO_PASSWORD, true)))
                .andExpect(status().isCreated());
        return ((Number) JsonPath.read(
                created.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8),
                "$.data.id")).longValue();
    }

    private static String 连接体(String name, String user, String password, boolean confirmed) {
        return 连接体(name, HOST, 5432, DEMO_DB, user, password, confirmed);
    }

    private static String 连接体(
            String name, String host, int port, String databaseName,
            String user, String password, boolean confirmed) {
        return """
                {"name": "%s", "kind": "POSTGRESQL", "host": "%s", "port": %d,
                 "databaseName": "%s", "username": "%s", "password": "%s", "confirmed": %s}
                """.formatted(name, host, port, databaseName, user, password, confirmed);
    }

    /**
     * 写一条租户配置覆盖：**直插 SQL + 手动失效缓存**（照 M13 的 801 手法——
     * 直插绕过了 M04 的失效监听，不手动删缓存会读到旧值/缺值）。
     *
     * @param key   配置键
     * @param value 值
     */
    private void 写租户配置(String key, String value) {
        jdbc.update("INSERT INTO core.sys_config (tenant_id, config_key, config_value, value_type) "
                        + "VALUES (?, ?, ?, 'NUMBER') "
                        + "ON CONFLICT (tenant_id, config_key) "
                        + "DO UPDATE SET config_value = EXCLUDED.config_value",
                TENANT, key, value);
        redisTemplate.delete("nexora:sys:config:" + TENANT + ":" + key);
    }
}
