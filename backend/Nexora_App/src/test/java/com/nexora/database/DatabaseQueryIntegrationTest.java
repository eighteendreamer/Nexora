package com.nexora.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.nexora.AbstractIntegrationTest;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.tenant.TenantContext;
import com.nexora.database.application.ConnectionCommandService;
import com.nexora.database.application.QueryExecutionService;
import com.nexora.database.application.SchemaQueryService;
import com.nexora.database.application.command.CreateConnectionCommand;
import com.nexora.database.application.command.ExecuteQueryCommand;
import com.nexora.database.domain.DatabaseErrorCode;
import com.nexora.database.domain.model.ConnectionParams;
import com.nexora.database.domain.model.DatabaseAccessSpec;
import com.nexora.database.domain.model.DatabaseConnection;
import com.nexora.database.domain.model.DatabaseKind;
import com.nexora.database.domain.model.DatabaseName;
import com.nexora.database.domain.model.HostName;
import com.nexora.database.domain.model.PortNumber;
import com.nexora.database.domain.model.QueryHistoryEntry;
import com.nexora.database.domain.model.QueryHistoryStatus;
import com.nexora.database.domain.port.DatabaseAccessPort;
import com.nexora.database.domain.repository.DatabaseConnectionRepository;
import com.nexora.database.domain.repository.QueryHistoryRepository;
import com.nexora.system.application.SystemConfigCommandService;
import com.nexora.system.application.command.SetSystemConfigCommand;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * M17 只读执行链集成测试（{@code 09-test-plan.md} §4.3 用例 941–960）——
 * <strong>真库两家族（PG 18.6 + MySQL 8.0.45）+ 写账号反例</strong>。
 *
 * <h2>⚠️ 前置（本机 {@code bigdata-major} 容器）</h2>
 * <p>{@code nexora_m17_demo} 演示库（PG + MySQL 各一份；读写账号各一；表 {@code demo_user}；
 * MySQL 侧含中文/emoji 行）——建法见 {@code scripts/m17-demo-fixture.sh}（幂等）。
 *
 * <h2>⚠️ 本类证明的三层防线（单测证明不了的）</h2>
 * <ol>
 *   <li><strong>写账号 + 会话只读</strong>：POSTGRESQL 的 DELETE / DML-CTE / {@code nextval}
 *       被服务器硬拒（评审表 943–945 —— <u>绕过检查器</u>的适配器层直测）；
 *       MySQL 的 DELETE 同样被拒（错误 1792）；</li>
 *   <li><strong>「真的发了」</strong>（946）：执行后会话状态可查
 *       （PG {@code current_setting('default_transaction_read_only')} = on /
 *       MySQL {@code @@transaction_read_only} = 1）；</li>
 *   <li><strong>超时与截断</strong>（951–956）：PG 服务端 {@code statement_timeout} 中止、
 *       MySQL {@code max_execution_time}（错误 3024）中止——都落 {@code TIMEOUT} 历史；
 *       行数帽 / 字节帽 → {@code truncated}（**不是错误**）。</li>
 * </ol>
 *
 * <h2>⚠️ 超时用「真实扫描」而不是 SLEEP/BENCHMARK（2026-10-13 实测钉死的坑）</h2>
 * <p>MySQL 8 的 {@code max_execution_time} 对 {@code SLEEP}/{@code BENCHMARK} 的中断
 * <strong>表现为「函数提前返回值」而不是报错</strong>（实测：SLEEP(5) 在 2s 返回 1、
 * BENCHMARK 返回 0，均无异常）——用它测超时会把「被中止」误判成「成功」。
 * 真实慢扫描才会得到错误 3024：{@code Query execution was interrupted}。
 * （这同时解释了 E2 期「SLEEP 未超时」的费解现象。）
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@DisplayName("M17 只读执行链 × 真库两家族（09 §4.3）")
class DatabaseQueryIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT = 9_970_201L;

    /** 演示库（bigdata-major 容器；读写账号各一）。 */
    private static final String HOST = "127.0.0.1";

    private static final String DEMO_DB = "nexora_m17_demo";

    private static final String RO_USER = "nexora_m17_ro";

    private static final String RW_USER = "nexora_m17_rw";

    private static final String DEMO_PASSWORD = "NexoraM17Demo2026x";

    private static final Instant AT = Instant.parse("2026-10-13T05:00:00Z");

    @Autowired
    private ConnectionCommandService connectionCommandService;

    @Autowired
    private QueryExecutionService executionService;

    @Autowired
    private SchemaQueryService schemaQueryService;

    @Autowired
    private DatabaseAccessPort accessPort;

    @Autowired
    private DatabaseConnectionRepository connectionRepository;

    @Autowired
    private QueryHistoryRepository historyRepository;

    @Autowired
    private SystemConfigCommandService systemConfigCommandService;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private JdbcTemplate jdbc;

    /**
     * 操作人解析器替换为 mock。
     *
     * <p>⚠️ 非 Web 的集成测试里没有 Sa-Token 请求上下文，{@code StpUtil} 会抛
     * 「SaTokenContext 未初始化」（{@code ProjectVisibilityFacadeIntegrationTest}
     * 已踩过同款——那里的注释逐字记录）。这里比它多一层：查询执行链需要
     * <strong>一个真实的 userId</strong>（历史行写操作者；拿不到会 401），
     * 因此 stub 出一个「已登录用户」而不是匿名。
     */
    @MockitoBean
    private CurrentOperatorResolver operatorResolver;

    @BeforeEach
    void 设置租户上下文与登录态() {
        TenantContext.set(String.valueOf(TENANT));
        when(operatorResolver.userId()).thenReturn(OptionalLong.of(9L));
        when(operatorResolver.resolve()).thenReturn("tester");
    }

    /** 清理（数据 + 租户配置 + 缓存——配置删了不失效缓存会让下一个用例读到旧值）。 */
    @AfterEach
    void 清理() {
        TenantContext.clear();
        jdbc.update("DELETE FROM infra.database_query_history WHERE tenant_id = ?", TENANT);
        jdbc.update("DELETE FROM infra.database_credential WHERE tenant_id = ?", TENANT);
        jdbc.update("DELETE FROM infra.database_connection WHERE tenant_id = ?", TENANT);
        jdbc.update("DELETE FROM core.sys_config WHERE tenant_id = ? AND config_key LIKE 'nexora.database.%'", TENANT);
        jdbc.update("DELETE FROM audit.audit_log WHERE tenant_id = ? AND action LIKE 'database.%'", TENANT);
        redisTemplate.delete(配置缓存键("nexora.database.query.timeout-seconds"));
        redisTemplate.delete(配置缓存键("nexora.database.query.max-rows"));
        redisTemplate.delete(配置缓存键("nexora.database.query.max-result-mb"));
    }

    @Nested
    @DisplayName("PostgreSQL 家族（只读往返 / 会话只读反例 / EXPLAIN / 超时 / 截断）")
    class Postgres {

        @Test
        @DisplayName("941：只读账号 SELECT 往返 —— 行值/列名/列档位精确")
        void 只读往返() {
            DatabaseConnection connection = 建连接(DatabaseKind.POSTGRESQL, "pg-读");

            QueryExecutionService.QueryResult result = 执行(
                    connection, "SELECT id, name, email FROM demo_user ORDER BY id");

            assertThat(result.outcome().rowCount()).isEqualTo(3);
            assertThat(result.outcome().truncated()).isFalse();
            assertThat(result.outcome().columns())
                    .extracting(meta -> meta.name())
                    .containsExactly("id", "name", "email");
            assertThat(result.outcome().columns().get(0).kind().name()).isEqualTo("NUMBER");
            assertThat(result.outcome().columns().get(1).kind().name()).isEqualTo("TEXT");
            assertThat(result.outcome().rows().get(0)).containsExactly("1", "alice", "a@x.com");
            // 历史：成功 + 行数（同一事务之外的读——直接查库）
            assertThat(最近历史(connection.id(), QueryHistoryStatus.SUCCEEDED))
                    .hasSize(1)
                    .allSatisfy(entry -> assertThat(entry.rowCount()).isEqualTo(3));
        }

        @Test
        @DisplayName("943：⚠️ 写账号 DELETE → 被**会话只读**拒（防线不依赖账号——E2 的落点）")
        void 写账号DELETE被拒() {
            assertThatThrownBy(() -> accessPort.executeQuery(
                    写账号规格(DatabaseKind.POSTGRESQL), "DELETE FROM demo_user", 100, 10, 20 * 1024 * 1024))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("read-only");
        }

        @Test
        @DisplayName("944：写账号 DML-CTE → 会话只读拒（检查器被绕过情形下的第二层）")
        void 写账号DMLCTE被拒() {
            assertThatThrownBy(() -> accessPort.executeQuery(
                    写账号规格(DatabaseKind.POSTGRESQL),
                    "WITH d AS (DELETE FROM demo_user RETURNING id) SELECT * FROM d",
                    100, 10, 20 * 1024 * 1024))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("read-only");
        }

        @Test
        @DisplayName("945：写账号 nextval → 会话只读拒（序列也是写）")
        void 写账号nextval被拒() {
            assertThatThrownBy(() -> accessPort.executeQuery(
                    写账号规格(DatabaseKind.POSTGRESQL), "SELECT nextval('demo_seq')", 100, 10, 20 * 1024 * 1024))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("read-only");
        }

        @Test
        @DisplayName("946：会话只读「真的发了」—— current_setting('default_transaction_read_only') = on")
        void 会话只读是真的() {
            var outcome = accessPort.executeQuery(
                    读账号规格(DatabaseKind.POSTGRESQL),
                    "SELECT current_setting('default_transaction_read_only')", 10, 10, 1024 * 1024);
            assertThat(outcome.rows()).containsExactly(List.of("on"));
        }

        @Test
        @DisplayName("947/948/949：EXPLAIN / EXPLAIN (FORMAT JSON) / EXPLAIN ANALYZE 三形态往返")
        void EXPLAIN三形态() {
            DatabaseConnection connection = 建连接(DatabaseKind.POSTGRESQL, "pg-explain");
            assertThat(执行(connection, "EXPLAIN SELECT id FROM demo_user")
                    .outcome().rowCount()).isPositive();
            assertThat(执行(connection, "EXPLAIN (FORMAT JSON) SELECT id FROM demo_user")
                    .outcome().rows().get(0).get(0)).contains("Plan");
            assertThat(执行(connection, "EXPLAIN ANALYZE SELECT count(*) FROM demo_user")
                    .outcome().rowCount()).isPositive();
        }

        @Test
        @DisplayName("950：EXPLAIN 内层 DML → 检查器拒（400）+ REJECTED 历史")
        void EXPLAIN内层DML被拒() {
            DatabaseConnection connection = 建连接(DatabaseKind.POSTGRESQL, "pg-explain-dml");
            assertThatThrownBy(() -> 执行(connection, "EXPLAIN DELETE FROM demo_user"))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(DatabaseErrorCode.DATABASE_SQL_NOT_ALLOWED);
            assertThat(最近历史(connection.id(), QueryHistoryStatus.REJECTED)).hasSize(1);
        }

        @Test
        @DisplayName("951/954：超时 —— 服务端 statement_timeout 中止（pg_sleep）→ TIMEOUT 历史")
        void 超时中止并落历史() {
            设置租户配置("nexora.database.query.timeout-seconds", "2");
            DatabaseConnection connection = 建连接(DatabaseKind.POSTGRESQL, "pg-超时");

            long start = System.currentTimeMillis();
            assertThatThrownBy(() -> 执行(connection, "SELECT pg_sleep(5)"))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(DatabaseErrorCode.DATABASE_QUERY_TIMEOUT);
            long elapsed = System.currentTimeMillis() - start;
            assertThat(elapsed).as("被服务器中止（不是等满 5 秒）").isLessThan(4_500);
            assertThat(最近历史(connection.id(), QueryHistoryStatus.TIMEOUT)).hasSize(1);
        }

        @Test
        @DisplayName("955：行数帽 —— maxRows=2 读 3 行 → truncated=true（**不是错误**）")
        void 行数帽截断() {
            var truncated = accessPort.executeQuery(
                    读账号规格(DatabaseKind.POSTGRESQL),
                    "SELECT id FROM demo_user ORDER BY id", 2, 10, 20 * 1024 * 1024);
            assertThat(truncated.truncated()).isTrue();
            assertThat(truncated.rowCount()).isEqualTo(2);
            var whole = accessPort.executeQuery(
                    读账号规格(DatabaseKind.POSTGRESQL),
                    "SELECT id FROM demo_user ORDER BY id", 10, 10, 20 * 1024 * 1024);
            assertThat(whole.truncated()).isFalse();
            assertThat(whole.rowCount()).isEqualTo(3);
        }

        @Test
        @DisplayName("956：字节帽 —— maxResultBytes=1000 读 3×400 字符 → truncated=true")
        void 字节帽截断() {
            var capped = accessPort.executeQuery(
                    读账号规格(DatabaseKind.POSTGRESQL),
                    "SELECT repeat('x', 400) FROM demo_user", 100, 10, 1000);
            assertThat(capped.truncated()).isTrue();
        }
    }

    @Nested
    @DisplayName("MySQL 家族（只读往返含中文 / 会话只读反例 / EXPLAIN / 超时 / 截断）")
    class MySql {

        @Test
        @DisplayName("942：只读账号 SELECT 往返 —— 含中文/emoji 字符集往返")
        void 只读往返含中文() {
            DatabaseConnection connection = 建连接(DatabaseKind.MYSQL, "mysql-读");

            QueryExecutionService.QueryResult result =
                    执行(connection, "SELECT name FROM demo_user WHERE email = 'zhang@x.com'");

            assertThat(result.outcome().rowCount()).isEqualTo(1);
            assertThat(result.outcome().rows().get(0).get(0)).isEqualTo("张三😀");
        }

        @Test
        @DisplayName("943m：写账号 DELETE → 被会话只读拒（MySQL 错误 1792：READ ONLY transaction）")
        void 写账号DELETE被拒() {
            assertThatThrownBy(() -> accessPort.executeQuery(
                    写账号规格(DatabaseKind.MYSQL), "DELETE FROM demo_user", 100, 10, 20 * 1024 * 1024))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("READ ONLY");
        }

        @Test
        @DisplayName("946m：会话只读「真的发了」—— @@transaction_read_only = 1")
        void 会话只读是真的() {
            var outcome = accessPort.executeQuery(
                    读账号规格(DatabaseKind.MYSQL), "SELECT @@transaction_read_only", 10, 10, 1024 * 1024);
            assertThat(outcome.rows()).containsExactly(List.of("1"));
        }

        @Test
        @DisplayName("947m：EXPLAIN SELECT 往返（MySQL）")
        void EXPLAIN往返() {
            DatabaseConnection connection = 建连接(DatabaseKind.MYSQL, "mysql-explain");
            assertThat(执行(connection, "EXPLAIN SELECT id FROM demo_user")
                    .outcome().rowCount()).isPositive();
        }

        @Test
        @DisplayName("952：超时 —— max_execution_time 中止真实慢扫描（错误 3024）→ TIMEOUT 历史")
        void 超时中止并落历史() {
            设置租户配置("nexora.database.query.timeout-seconds", "2");
            DatabaseConnection connection = 建连接(DatabaseKind.MYSQL, "mysql-超时");

            // ⚠️ 用「真实慢扫描」而不是 SLEEP/BENCHMARK：MySQL 对后者的中断是
            //    「函数提前返回值」（无异常）——测超时必须用会产生 3024 的语句。
            assertThatThrownBy(() -> 执行(connection,
                    "SELECT COUNT(*) FROM information_schema.columns a"
                            + " JOIN information_schema.columns b"
                            + " JOIN information_schema.columns c"))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(DatabaseErrorCode.DATABASE_QUERY_TIMEOUT);
            assertThat(最近历史(connection.id(), QueryHistoryStatus.TIMEOUT)).hasSize(1);
        }

        @Test
        @DisplayName("955m：行数帽截断（MySQL）")
        void 行数帽截断() {
            var truncated = accessPort.executeQuery(
                    读账号规格(DatabaseKind.MYSQL),
                    "SELECT id FROM demo_user ORDER BY id", 2, 10, 20 * 1024 * 1024);
            assertThat(truncated.truncated()).isTrue();
            assertThat(truncated.rowCount()).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("历史与审计 / 失败族 / 软删（957–960）")
    class HistoryAndAudit {

        @Test
        @DisplayName("957：成功 → 历史行 + 审计一条（detail **不含 SQL 原文**）")
        void 成功落历史与审计() {
            DatabaseConnection connection = 建连接(DatabaseKind.POSTGRESQL, "审计");
            执行(connection, "SELECT id FROM demo_user");

            Map<String, Object> row = jdbc.queryForMap(
                    "SELECT detail, high_risk FROM audit.audit_log"
                            + " WHERE action = 'database.query.execute' AND resource_id = ?"
                            + " ORDER BY id DESC LIMIT 1",
                    String.valueOf(connection.id()));
            assertThat(row.get("high_risk")).isEqualTo(true);
            assertThat((String) row.get("detail"))
                    .as("审计 detail 绝不写 SQL 原文（D110）")
                    .doesNotContain("SELECT")
                    .doesNotContain("demo_user");
        }

        @Test
        @DisplayName("958：被拒 → REJECTED 历史 + database.query.rejected 审计")
        void 被拒落历史与审计() {
            DatabaseConnection connection = 建连接(DatabaseKind.POSTGRESQL, "被拒审计");
            assertThatThrownBy(() -> 执行(connection, "DROP TABLE demo_user"))
                    .isInstanceOf(NexoraException.class);

            assertThat(最近历史(connection.id(), QueryHistoryStatus.REJECTED))
                    .hasSize(1)
                    .allSatisfy(entry -> assertThat(entry.violationRule()).isNotBlank());
            Integer count = jdbc.queryForObject(
                    "SELECT count(*) FROM audit.audit_log"
                            + " WHERE action = 'database.query.rejected' AND resource_id = ?",
                    Integer.class, String.valueOf(connection.id()));
            assertThat(count).isEqualTo(1);
        }

        @Test
        @DisplayName("959：连接失败族 —— 不可达端口 502 + 错凭据 502，两者历史都落 FAILED")
        void 连接失败族落FAILED历史() {
            // (a) 不可达端口
            DatabaseConnection unreachable = connectionCommandService.create(TENANT,
                    new CreateConnectionCommand("不可达", DatabaseKind.POSTGRESQL, HOST, 59_999,
                            DEMO_DB, null, null, RO_USER, DEMO_PASSWORD, true),
                    "tester", Instant.now());
            assertThatThrownBy(() -> 执行(unreachable, "SELECT 1"))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(DatabaseErrorCode.DATABASE_CONNECT_FAILED);
            assertThat(最近历史(unreachable.id(), QueryHistoryStatus.FAILED)).hasSize(1);

            // (b) 错凭据（密码真的是错的——不是编造的字段）
            DatabaseConnection badCredential = 建连接(DatabaseKind.POSTGRESQL, "错凭据", HOST, 5432,
                    RO_USER, "definitely-wrong-password");
            assertThatThrownBy(() -> 执行(badCredential, "SELECT 1"))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(DatabaseErrorCode.DATABASE_AUTH_FAILED);
            assertThat(最近历史(badCredential.id(), QueryHistoryStatus.FAILED)).hasSize(1);
        }

        @Test
        @DisplayName("960：软删连接 → 执行/元数据全 404；**历史仍可读**（快照名）")
        void 软删后历史仍可读() {
            DatabaseConnection connection = 建连接(DatabaseKind.POSTGRESQL, "软删");
            执行(connection, "SELECT id FROM demo_user");

            assertThat(connectionRepository.softDelete(
                    TENANT, connection.id(), connection.version(), Instant.now(), "tester")).isTrue();

            assertThatThrownBy(() -> 执行(connection, "SELECT 1"))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(DatabaseErrorCode.DATABASE_CONNECTION_NOT_FOUND);
            assertThatThrownBy(() -> schemaQueryService.databases(TENANT, connection.id()))
                    .isInstanceOf(NexoraException.class)
                    .extracting(ex -> ((NexoraException) ex).getErrorCode())
                    .isEqualTo(DatabaseErrorCode.DATABASE_CONNECTION_NOT_FOUND);
            assertThat(最近历史(connection.id(), QueryHistoryStatus.SUCCEEDED))
                    .hasSize(1)
                    .allSatisfy(entry ->
                            assertThat(entry.connectionNameSnapshot()).isEqualTo("软删"));
        }
    }

    // ────────────────────────── 夹具 ──────────────────────────

    /**
     * 经写服务建一条连接（走真实创建链：三步序 + 加密）。
     *
     * @param kind 家族
     * @param name 名称
     * @return 连接
     */
    private DatabaseConnection 建连接(DatabaseKind kind, String name) {
        return 建连接(kind, name, HOST, kind == DatabaseKind.POSTGRESQL ? 5432 : 3306,
                RO_USER, DEMO_PASSWORD);
    }

    /**
     * 经写服务建一条连接（指定地址与凭据）。
     *
     * @param kind     家族
     * @param name     名称
     * @param host     主机
     * @param port     端口
     * @param user     账号
     * @param password 明文密码
     * @return 连接
     */
    private DatabaseConnection 建连接(
            DatabaseKind kind, String name, String host, int port, String user, String password) {
        return connectionCommandService.create(TENANT, new CreateConnectionCommand(
                        name, kind, host, port, DEMO_DB, null, null, user, password, true),
                "tester", Instant.now());
    }

    /**
     * 读账号访问规格（**绕过写服务的直连规格** —— 适配器层用例用）。
     *
     * @param kind 家族
     * @return 规格
     */
    private DatabaseAccessSpec 读账号规格(DatabaseKind kind) {
        return 规格(kind, RO_USER);
    }

    /**
     * 写账号访问规格 —— 会话只读反例用。
     *
     * @param kind 家族
     * @return 规格
     */
    private DatabaseAccessSpec 写账号规格(DatabaseKind kind) {
        return 规格(kind, RW_USER);
    }

    private DatabaseAccessSpec 规格(DatabaseKind kind, String user) {
        return new DatabaseAccessSpec(
                kind, new HostName(HOST),
                new PortNumber(kind == DatabaseKind.POSTGRESQL ? 5432 : 3306),
                new DatabaseName(DEMO_DB), ConnectionParams.empty(), user, DEMO_PASSWORD);
    }

    /**
     * 经执行链执行。
     *
     * @param connection 连接
     * @param sql        SQL
     * @return 执行结果
     */
    private QueryExecutionService.QueryResult 执行(DatabaseConnection connection, String sql) {
        return executionService.execute(
                TENANT, new ExecuteQueryCommand(connection.id(), sql), Instant.now());
    }

    /**
     * 查该连接的最近历史（按状态）。
     *
     * @param connectionId 连接标识
     * @param status       状态
     * @return 历史行
     */
    private List<QueryHistoryEntry> 最近历史(long connectionId, QueryHistoryStatus status) {
        return historyRepository.findPage(TENANT, connectionId, status, null, null, 0, 20);
    }

    /**
     * 设置租户级配置（走 M04 写服务 —— 顺带覆盖「M13/M17 读 M04」的真实链路）。
     *
     * @param key   配置键
     * @param value 值
     */
    private void 设置租户配置(String key, String value) {
        systemConfigCommandService.setConfig(
                TENANT, new SetSystemConfigCommand(key, value, "NUMBER", "M17 集成测试（临时）"));
    }

    /**
     * 配置缓存键（与 M04 的 {@code SysCacheKeys.config} 同构）。
     *
     * @param key 配置键
     * @return Redis 键
     */
    private String 配置缓存键(String key) {
        return "nexora:sys:config:" + TENANT + ":" + key;
    }
}
