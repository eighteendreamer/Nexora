package com.nexora.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.database.domain.model.ConnectionName;
import com.nexora.database.domain.model.ConnectionParams;
import com.nexora.database.domain.model.ConnectionStatus;
import com.nexora.database.domain.model.CredentialUsername;
import com.nexora.database.domain.model.DatabaseConnection;
import com.nexora.database.domain.model.DatabaseCredential;
import com.nexora.database.domain.model.DatabaseKind;
import com.nexora.database.domain.model.DatabaseName;
import com.nexora.database.domain.model.HostName;
import com.nexora.database.domain.model.PortNumber;
import com.nexora.database.domain.model.QueryHistoryEntry;
import com.nexora.database.domain.model.QueryHistoryStatus;
import com.nexora.database.domain.model.SqlText;
import com.nexora.database.domain.repository.DatabaseConnectionRepository;
import com.nexora.database.domain.repository.DatabaseCredentialRepository;
import com.nexora.database.domain.repository.QueryHistoryRepository;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * M17 持久化层集成测试（{@code 09-test-plan.md} §4.1 库层形状 + §4.2 租户隔离 + 仓储往返）。
 *
 * <h2>⚠️ 本类刻意不加类级 {@code @Transactional}</h2>
 * <p>它要在一个类里测多条 CHECK 违例：类级事务下一次违例会让整个事务 aborted、
 * 后续语句全失败（表现成「第一个用例过了、后面全 ERROR」—— {@code MEMORY.md} 2.10）。
 *
 * <h2>⚠️ 库层 CHECK 只能用<u>原生 SQL</u> 测</h2>
 * <p>仓储写不出非法对象（领域构造器挡在前面）——「CHECK 真的在拦」必须
 * <strong>绕开领域层</strong>才测得出。而那正是这些约束的意义：挡住绕过领域层的写。
 *
 * <h2>⚠️ 本类把 {@code 03} §四 的「39 项真插一条」（14 合法 / 25 被拒）变成永久用例</h2>
 * <p>临时 schema 的探针已跑过一次（当时 0 与预期不符）——这里是<strong>真实库 + 真实迁移</strong>
 * 的版本，并补上「迁移真的应用到了」（查 {@code flyway_schema_history}，不是「Flyway 报成功」）
 * 与「仓储往返（预取主键创建 / jsonb / 乐观锁 / 软删）」。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@DisplayName("M17 持久化层（09 §4.1 库层形状 + §4.2 租户隔离 + 仓储往返）")
class DatabasePersistenceIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT = 9_970_001L;

    private static final long OTHER_TENANT = 9_970_002L;

    private static final Instant AT = Instant.parse("2026-10-13T04:00:00Z");

    @Autowired
    private DatabaseConnectionRepository connectionRepository;

    @Autowired
    private DatabaseCredentialRepository credentialRepository;

    @Autowired
    private QueryHistoryRepository historyRepository;

    @Autowired
    private JdbcTemplate jdbc;

    /** 清理（先子后父的口径：本模块无外键，但保持同一习惯）。 */
    @AfterEach
    void 清理() {
        for (long tenant : new long[] {TENANT, OTHER_TENANT}) {
            jdbc.update("DELETE FROM infra.database_query_history WHERE tenant_id = ?", tenant);
            jdbc.update("DELETE FROM infra.database_credential WHERE tenant_id = ?", tenant);
            jdbc.update("DELETE FROM infra.database_connection WHERE tenant_id = ?", tenant);
        }
    }

    @Nested
    @DisplayName("§4.1 库层形状（CHECK / 唯一索引 —— 逐条断言「对的那条」）")
    class Constraints {

        @Test
        @DisplayName("905：合法三行全部插入成功（先证明约束不拦好数据）")
        void 合法行全部通过() {
            long connectionId = 直插连接(TENANT, "合法连接");
            long credentialId = 直插凭据(TENANT, connectionId, "v1:QUJD");
            // 连接补上 credential 引用（真实流程里由仓储在创建时写下）
            jdbc.update("UPDATE infra.database_connection SET credential_id = ? WHERE id = ?",
                    credentialId, connectionId);
            直插历史(TENANT, connectionId, "SUCCEEDED", null, 1, 5L);
            assertThat(credentialId).isPositive();
        }

        @Test
        @DisplayName("906：host 含 `?` / `/` / 空白 → ck_database_connection_host_shape（注入面第二道闸）")
        void host注入面被拒() {
            断言被拒("ck_database_connection_host_shape",
                    "db.example.com?options=-c", null);
            断言被拒("ck_database_connection_host_shape",
                    "db.example.com/other", null);
            断言被拒("ck_database_connection_host_shape",
                    "db example.com", null);
        }

        @Test
        @DisplayName("907：port 越界（0 / 70000）→ ck_database_connection_port")
        void 端口越界被拒() {
            断言被拒("ck_database_connection_port", "db.example.com", 0);
            断言被拒("ck_database_connection_port", "db.example.com", 70_000);
        }

        @Test
        @DisplayName("908：kind = ORACLE → ck_database_connection_kind（白名单=枚举本身）")
        void 家族白名单被拒() {
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO infra.database_connection
                        (tenant_id, name, kind, host, port, credential_id, created_at, updated_at)
                    VALUES (?, 'x', 'ORACLE', 'db.example.com', 1521, 99999, now(), now())
                    """, TENANT)).hasMessageContaining("ck_database_connection_kind");
        }

        @Test
        @DisplayName("909：连接名空白 → ck_database_connection_name_not_blank")
        void 名称空白被拒() {
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO infra.database_connection
                        (tenant_id, name, kind, host, port, credential_id, created_at, updated_at)
                    VALUES (?, '   ', 'POSTGRESQL', 'db.example.com', 5432, 99999, now(), now())
                    """, TENANT)).hasMessageContaining("ck_database_connection_name_not_blank");
        }

        @Test
        @DisplayName("910：库名含引号/空白 → ck_database_connection_database_shape")
        void 库名形状被拒() {
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO infra.database_connection
                        (tenant_id, name, kind, host, port, database_name, credential_id,
                         created_at, updated_at)
                    VALUES (?, 'x2', 'POSTGRESQL', 'db.example.com', 5432, 'sh"op', 99999, now(), now())
                    """, TENANT)).hasMessageContaining("ck_database_connection_database_shape");
        }

        @Test
        @DisplayName("911：params 非 object（数组）→ ck_database_connection_params_object")
        void params形状被拒() {
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO infra.database_connection
                        (tenant_id, name, kind, host, port, params, credential_id,
                         created_at, updated_at)
                    VALUES (?, 'x3', 'POSTGRESQL', 'db.example.com', 5432, '[]'::jsonb, 99999,
                            now(), now())
                    """, TENANT)).hasMessageContaining("ck_database_connection_params_object");
        }

        @Test
        @DisplayName("912：credential_id = 0 → ck_database_connection_credential_positive")
        void 凭据引用非正被拒() {
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO infra.database_connection
                        (tenant_id, name, kind, host, port, credential_id, created_at, updated_at)
                    VALUES (?, 'x4', 'POSTGRESQL', 'db.example.com', 5432, 0, now(), now())
                    """, TENANT)).hasMessageContaining("ck_database_connection_credential_positive");
        }

        @Test
        @DisplayName("913：同租户重名 → uk_database_connection_name（部分唯一索引）")
        void 重名被拒() {
            直插连接(TENANT, "重名连接");
            assertThatThrownBy(() -> 直插连接(TENANT, "重名连接"))
                    .hasMessageContaining("uk_database_connection_name");
        }

        @Test
        @DisplayName("914：⚠️⚠️ 明文密码入库 → ck_database_credential_secret_prefix（核心防线）")
        void 明文密码入库被拒() {
            long connectionId = 直插连接(TENANT, "明文防线");
            断言被拒("ck_database_credential_secret_prefix",
                    connectionId, "mypassword123");
            // 反例同场：合法密文放行（证明拦的是前缀而不是「不像密码的串」）
            直插凭据(TENANT, connectionId, "v1:QUJD");
            assertThat(直插凭据(TENANT, 直插连接(TENANT, "明文防线2"), "v2:QUJD"))
                    .isPositive();
        }

        @Test
        @DisplayName("915：密文空白 → ck_database_credential_secret_not_blank")
        void 密文空白被拒() {
            long connectionId = 直插连接(TENANT, "空密文");
            断言被拒("ck_database_credential_secret_not_blank", connectionId, "   ");
        }

        @Test
        @DisplayName("916：username 含引号 → ck_database_credential_username_shape")
        void 账号名形状被拒() {
            long connectionId = 直插连接(TENANT, "账号名");
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO infra.database_credential
                        (tenant_id, connection_id, username, encrypted_secret, key_version,
                         created_at, updated_at)
                    VALUES (?, ?, 'ne"xora', 'v1:QUJD', 'v1', now(), now())
                    """, TENANT, connectionId)).hasMessageContaining("ck_database_credential_username_shape");
        }

        @Test
        @DisplayName("917：同连接第二条凭据 → uk_database_credential_connection（1:1）")
        void 凭据一比一被拒() {
            long connectionId = 直插连接(TENANT, "一对一");
            直插凭据(TENANT, connectionId, "v1:QUJD");
            assertThatThrownBy(() -> 直插凭据(TENANT, connectionId, "v1:QUJD"))
                    .hasMessageContaining("uk_database_credential_connection");
        }

        @Test
        @DisplayName("918：历史 REJECTED 缺规则号 → ck_database_query_history_status_shape")
        void 被拒缺规则号被拒() {
            long connectionId = 直插连接(TENANT, "形状-拒");
            断言历史被拒(connectionId, "REJECTED", null, null, null);
            // 反例：带上规则号放行
            直插历史(TENANT, connectionId, "REJECTED", "R3", null, null);
        }

        @Test
        @DisplayName("919：历史 SUCCEEDED 缺行数 → ck_..._status_shape（双向，不是单向）")
        void 成功缺行数被拒() {
            long connectionId = 直插连接(TENANT, "形状-成");
            断言历史被拒(connectionId, "SUCCEEDED", null, null, 5L);
            // 反例：REJECTED 带行数同样被拒（另一方向）
            断言历史被拒(connectionId, "REJECTED", "R1", 3, null);
        }

        @Test
        @DisplayName("920：SQL 空白 → ck_..._sql_not_blank；超 64KB（字节）→ ck_..._sql_size")
        void SQL体积约束() {
            long connectionId = 直插连接(TENANT, "SQL 体积");
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO infra.database_query_history
                        (tenant_id, connection_id, connection_name, user_id, username,
                         sql_text, status, violation_rule, created_at)
                    VALUES (?, ?, 'x', 1, 'u', '   ', 'REJECTED', 'R2', now())
                    """, TENANT, connectionId)).hasMessageContaining("ck_database_query_history_sql_not_blank");
            // 64KB 是**字节**口径：中文 22000 字符 = 66000 字节 → 拒
            String oversized = "中".repeat(22_000);
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO infra.database_query_history
                        (tenant_id, connection_id, connection_name, user_id, username,
                         sql_text, status, violation_rule, created_at)
                    VALUES (?, ?, 'x', 1, 'u', ?, 'REJECTED', 'R2', now())
                    """, TENANT, connectionId, oversized))
                    .hasMessageContaining("ck_database_query_history_sql_size");
        }

        @Test
        @DisplayName("921：历史 user_id = 0 → ck_..._user_positive；status 五态外 → ck_..._status")
        void 历史枚举与正数() {
            long connectionId = 直插连接(TENANT, "历史枚举");
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO infra.database_query_history
                        (tenant_id, connection_id, connection_name, user_id, username, sql_text,
                         status, violation_rule, created_at)
                    VALUES (?, ?, 'x', 0, 'u', 'SELECT 1', 'REJECTED', 'R2', now())
                    """, TENANT, connectionId)).hasMessageContaining("ck_database_query_history_user_positive");
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO infra.database_query_history
                        (tenant_id, connection_id, connection_name, user_id, username, sql_text,
                         status, violation_rule, created_at)
                    VALUES (?, ?, 'x', 1, 'u', 'SELECT 1', 'CANCELLED', 'R2', now())
                    """, TENANT, connectionId)).hasMessageContaining("ck_database_query_history_status");
        }

        @Test
        @DisplayName("922：软删后同名重建放行（部分唯一索引释放名字）")
        void 软删释放名字() {
            long first = 直插连接(TENANT, "可复用名字");
            jdbc.update("UPDATE infra.database_connection SET deleted_at = now() WHERE id = ?", first);
            assertThat(直插连接(TENANT, "可复用名字")).isPositive();
        }

        @Test
        @DisplayName("923：一个凭据不被两条未删连接引用 → uk_database_connection_credential")
        void 连接侧一号一凭据() {
            long connectionA = 直插连接(TENANT, "引用-a");
            long credentialId = 直插凭据(TENANT, connectionA, "v1:QUJD");
            // 让 A 真的引用该凭据（直插夹具默认的 credential_id 是占位——这里要真实引用）
            jdbc.update("UPDATE infra.database_connection SET credential_id = ? WHERE id = ?",
                    credentialId, connectionA);
            assertThatThrownBy(() -> jdbc.update("""
                    INSERT INTO infra.database_connection
                        (tenant_id, name, kind, host, port, credential_id, created_at, updated_at)
                    VALUES (?, '引用-b', 'POSTGRESQL', 'db.example.com', 5432, ?, now(), now())
                    """, TENANT, credentialId)).hasMessageContaining("uk_database_connection_credential");
        }
    }

    @Nested
    @DisplayName("§4.1 迁移（真的应用到了 —— 不是「Flyway 报成功」）")
    class Migration {

        @Test
        @DisplayName("924：flyway_schema_history 里 V1700 success=true")
        void 迁移真的跑过() {
            Boolean success = jdbc.queryForObject(
                    "SELECT success FROM flyway_schema_history WHERE version = '1700'",
                    Boolean.class);
            assertThat(success).isTrue();
        }

        @Test
        @DisplayName("925：V17xx 恰好一条（防回填空号）")
        void 唯一版本号() {
            Integer count = jdbc.queryForObject(
                    "SELECT count(*) FROM flyway_schema_history WHERE version LIKE '17%'",
                    Integer.class);
            assertThat(count).isEqualTo(1);
        }

        @Test
        @DisplayName("926：迁移文件不含「美元符紧跟左花括号」（Flyway 占位符禁令）")
        void 迁移文件无占位符() throws IOException {
            try (InputStream in = getClass().getClassLoader()
                    .getResourceAsStream("db/migration/database/V1700__database_core.sql")) {
                assertThat(in).as("迁移文件应在模块 resources 里").isNotNull();
                String sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                assertThat(sql).doesNotContain("${");
            }
        }

        @Test
        @DisplayName("927：密码前缀 CHECK 用正则而不是 LIKE（V1003 教训的永久守卫）")
        void 密文前缀是同正则() {
            // 直接查约束定义：必须包含 `~ '^v[0-9]+:'` 形态（正则），而不是 `LIKE 'v%:'`
            String definition = jdbc.queryForObject("""
                    SELECT pg_get_constraintdef(oid) FROM pg_constraint
                    WHERE conname = 'ck_database_credential_secret_prefix'
                    """, String.class);
            assertThat(definition).contains("~").doesNotContain("LIKE");
        }
    }

    @Nested
    @DisplayName("仓储往返（预取主键创建 / jsonb / 乐观锁 / 软删 / 历史）")
    class Repositories {

        @Test
        @DisplayName("928：预取主键 → 先建凭据 → 以预取主键建连接（双引用环的三步序，真库验证）")
        void 三步序创建() {
            long connectionId = connectionRepository.reserveNextId();
            DatabaseCredential credential = credentialRepository.insert(new DatabaseCredential(
                    TENANT, connectionId, new CredentialUsername("nexora_ro"), "v1:QUJD", "v1",
                    "tester", AT));
            DatabaseConnection pending = new DatabaseConnection(
                    TENANT, new ConnectionName("三步序"), DatabaseKind.POSTGRESQL,
                    new HostName("db.example.com"), new PortNumber(5432), new DatabaseName("shop"),
                    new ConnectionParams(Map.of("sslmode", "require")), null, credential.id(),
                    "tester", AT);
            DatabaseConnection saved =
                    connectionRepository.insertWithReservedId(pending, connectionId);

            assertThat(saved.id()).isEqualTo(connectionId);
            assertThat(saved.credentialId()).isEqualTo(credential.id());
            // jsonb 往返（params 是 jsonb 列——值要一字不差回来）
            assertThat(connectionRepository.findById(TENANT, connectionId))
                    .hasValueSatisfying(found -> {
                        assertThat(found.params().get("sslmode")).hasValue("require");
                        assertThat(found.name().value()).isEqualTo("三步序");
                    });
            assertThat(credentialRepository.findByConnectionId(TENANT, connectionId))
                    .hasValueSatisfying(found ->
                            assertThat(found.username().value()).isEqualTo("nexora_ro"));
        }

        @Test
        @DisplayName("929：updateWithVersion —— 版本递增 + 清空默认库真写 NULL（ignoreNulls=false）")
        void 更新与清空() {
            long connectionId = 建完整对("更新用例");
            DatabaseConnection loaded = connectionRepository.findById(TENANT, connectionId).orElseThrow();
            loaded.changeDatabase(null, "tester", AT.plusSeconds(1));
            DatabaseConnection updated = connectionRepository.updateWithVersion(loaded).orElseThrow();

            assertThat(updated.version()).isEqualTo(loaded.version() + 1);
            assertThat(connectionRepository.findById(TENANT, connectionId).orElseThrow().databaseName())
                    .isNull();
            // 过期版本（旧 version）再更新 → 空（乐观锁真的在拦）
            assertThat(connectionRepository.updateWithVersion(loaded)).isEmpty();
        }

        @Test
        @DisplayName("930：软删 —— findById 不可见、跨租户 softDelete = false")
        void 软删语义() {
            long connectionId = 建完整对("软删用例");
            DatabaseConnection loaded = connectionRepository.findById(TENANT, connectionId).orElseThrow();

            assertThat(connectionRepository.softDelete(
                    OTHER_TENANT, connectionId, loaded.version(), AT, "x")).isFalse();
            assertThat(connectionRepository.softDelete(
                    TENANT, connectionId, loaded.version(), AT, "tester")).isTrue();
            assertThat(connectionRepository.findById(TENANT, connectionId)).isEmpty();
        }

        @Test
        @DisplayName("931：凭据轮换 —— rotationNo/version 递增、密文替换；软删后 findByConnectionId 为空")
        void 凭据轮换与软删() {
            long connectionId = 建完整对("轮换用例");
            DatabaseCredential credential =
                    credentialRepository.findByConnectionId(TENANT, connectionId).orElseThrow();
            credential.replace(new CredentialUsername("new_user"), "v1:TkVX", "v1", "tester",
                    AT.plusSeconds(1));
            DatabaseCredential rotated =
                    credentialRepository.updateWithVersion(credential).orElseThrow();

            assertThat(rotated.rotationNo()).isEqualTo(1);
            assertThat(rotated.version()).isEqualTo(credential.version() + 1);
            assertThat(rotated.username().value()).isEqualTo("new_user");

            rotated.softDelete(AT.plusSeconds(2));
            credentialRepository.updateWithVersion(rotated);
            assertThat(credentialRepository.findByConnectionId(TENANT, connectionId)).isEmpty();
        }

        @Test
        @DisplayName("932：历史 append + 五态过滤分页 + count 同口径 + 快照列原样")
        void 历史分页过滤() {
            long connectionId = 建完整对("历史用例");
            historyRepository.append(QueryHistoryEntry.rejected(
                    TENANT, connectionId, "历史用例", 9L, "alice", "shop",
                    new SqlText("DROP TABLE t"), "R3", AT));
            historyRepository.append(QueryHistoryEntry.succeeded(
                    TENANT, connectionId, "历史用例", 9L, "alice", "shop",
                    new SqlText("SELECT 1"), 1, 5L, AT.plusSeconds(1)));
            historyRepository.append(QueryHistoryEntry.succeeded(
                    TENANT, connectionId, "历史用例", 9L, "alice", "shop",
                    new SqlText("SELECT 2"), 2, 6L, AT.plusSeconds(2)));

            assertThat(historyRepository.count(TENANT, null, null, null, null)).isEqualTo(3);
            assertThat(historyRepository.count(TENANT, null, QueryHistoryStatus.REJECTED, null, null))
                    .isEqualTo(1);
            List<QueryHistoryEntry> succeeded = historyRepository.findPage(
                    TENANT, connectionId, QueryHistoryStatus.SUCCEEDED, null, null, 0, 10);
            assertThat(succeeded).hasSize(2);
            assertThat(succeeded.get(0).sqlText().value()).isEqualTo("SELECT 2"); // 倒序：新的在前
            assertThat(succeeded.get(0).connectionNameSnapshot()).isEqualTo("历史用例");
            // 非法组合读不到（REJECTED 行带规则号）
            assertThat(historyRepository.findPage(
                    TENANT, null, QueryHistoryStatus.REJECTED, null, null, 0, 10))
                    .allSatisfy(entry -> assertThat(entry.violationRule()).isEqualTo("R3"));
        }

        @Test
        @DisplayName("933：deleteBefore —— **严格小于** cutoff（恰好等于的行保留），且只删本租户")
        void 历史清理边界() {
            long connectionId = 建完整对("清理边界");
            Instant cutoff = AT.plusSeconds(100);
            historyRepository.append(QueryHistoryEntry.succeeded(
                    TENANT, connectionId, "清理边界", 9L, "alice", null,
                    new SqlText("SELECT 1"), 1, 1L, cutoff.minusSeconds(1)));
            historyRepository.append(QueryHistoryEntry.succeeded(
                    TENANT, connectionId, "清理边界", 9L, "alice", null,
                    new SqlText("SELECT 1"), 1, 1L, cutoff));
            historyRepository.append(QueryHistoryEntry.succeeded(
                    OTHER_TENANT, connectionId, "别人", 9L, "bob", null,
                    new SqlText("SELECT 1"), 1, 1L, cutoff.minusSeconds(1)));

            int deleted = historyRepository.deleteBefore(TENANT, cutoff);
            assertThat(deleted).isEqualTo(1);
            assertThat(historyRepository.count(TENANT, null, null, null, null)).isEqualTo(1);
            assertThat(historyRepository.count(OTHER_TENANT, null, null, null, null)).isEqualTo(1);
            assertThat(historyRepository.findDistinctTenantIds()).contains(TENANT, OTHER_TENANT);
        }
    }

    @Nested
    @DisplayName("§4.2 租户隔离（仓储层）")
    class Isolation {

        @Test
        @DisplayName("934：跨租户读不到 / 更不到 / 删不到连接与凭据")
        void 连接凭据隔离() {
            long connectionId = 建完整对("隔离用例");

            assertThat(connectionRepository.findById(OTHER_TENANT, connectionId)).isEmpty();
            assertThat(credentialRepository.findByConnectionId(OTHER_TENANT, connectionId)).isEmpty();
            assertThat(connectionRepository.findByName(OTHER_TENANT, new ConnectionName("隔离用例")))
                    .isEmpty();
            assertThat(connectionRepository.count(OTHER_TENANT)).isZero();

            DatabaseConnection mine = connectionRepository.findById(TENANT, connectionId).orElseThrow();
            DatabaseConnection forged = DatabaseConnection.restore(
                    mine.id(), OTHER_TENANT, mine.name(), mine.kind(), mine.host(), mine.port(),
                    mine.databaseName(), mine.params(), null, mine.credentialId(),
                    ConnectionStatus.ENABLED, mine.version(), AT, "x", AT, "x", null);
            assertThat(connectionRepository.updateWithVersion(forged)).isEmpty();
        }

        @Test
        @DisplayName("935：历史跨租户读不到（findPage/count 带 tenant）")
        void 历史隔离() {
            long connectionId = 建完整对("历史隔离");
            historyRepository.append(QueryHistoryEntry.succeeded(
                    TENANT, connectionId, "历史隔离", 9L, "alice", null,
                    new SqlText("SELECT 1"), 1, 1L, AT));

            assertThat(historyRepository.count(OTHER_TENANT, null, null, null, null)).isZero();
            assertThat(historyRepository.findPage(OTHER_TENANT, null, null, null, null, 0, 10))
                    .isEmpty();
        }
    }

    // ────────────────────────── 夹具 ──────────────────────────

    /**
     * 直插连接夹具的凭据引用占位（**每次调用唯一** —— 连接侧有
     * {@code uk_database_connection_credential} 部分唯一索引，同一测试里插两条连接
     * 若用同一个占位值会撞它：测试夹具自己踩了「1:1 是硬约束」这件事）。
     */
    private static final java.util.concurrent.atomic.AtomicLong CREDENTIAL_REF_SEQ =
            new java.util.concurrent.atomic.AtomicLong(900_000_000L);

    /**
     * 直插一条合法连接（原始 SQL —— 绕开领域层）。
     *
     * @param tenant 租户
     * @param name   名称
     * @return 主键
     */
    private long 直插连接(long tenant, String name) {
        return jdbc.queryForObject("""
                INSERT INTO infra.database_connection
                    (tenant_id, name, kind, host, port, credential_id, created_at, updated_at)
                VALUES (?, ?, 'POSTGRESQL', 'db.example.com', 5432, ?, now(), now())
                RETURNING id
                """, Long.class, tenant, name, CREDENTIAL_REF_SEQ.incrementAndGet());
    }

    /**
     * 直插一条合法凭据。
     *
     * @param tenant       租户
     * @param connectionId 连接标识
     * @param secret       密文
     * @return 主键
     */
    private long 直插凭据(long tenant, long connectionId, String secret) {
        return jdbc.queryForObject("""
                INSERT INTO infra.database_credential
                    (tenant_id, connection_id, username, encrypted_secret, key_version,
                     created_at, updated_at)
                VALUES (?, ?, 'nexora_ro', ?, 'v1', now(), now())
                RETURNING id
                """, Long.class, tenant, connectionId, secret);
    }

    /**
     * 直插一条合法历史行。
     *
     * @param tenant       租户
     * @param connectionId 连接标识
     * @param status       状态
     * @param rule         规则号（可空）
     * @param rowCount     行数（可空）
     * @param elapsed      耗时（可空）
     * @return 主键
     */
    private long 直插历史(
            long tenant, long connectionId, String status, String rule, Integer rowCount, Long elapsed) {
        return jdbc.queryForObject("""
                INSERT INTO infra.database_query_history
                    (tenant_id, connection_id, connection_name, user_id, username, sql_text,
                     status, violation_rule, row_count, elapsed_millis, created_at)
                VALUES (?, ?, 'x', 1, 'u', 'SELECT 1', ?, ?, ?, ?, now())
                RETURNING id
                """, Long.class, tenant, connectionId, status, rule, rowCount, elapsed);
    }

    /**
     * 断言连接插入被指定约束拒（host 形状家族用）。
     *
     * @param constraint 约束名
     * @param host       主机
     * @param port       端口（空则 5432）
     */
    private void 断言被拒(String constraint, String host, Integer port) {
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO infra.database_connection
                    (tenant_id, name, kind, host, port, credential_id, created_at, updated_at)
                VALUES (?, 'probe', 'POSTGRESQL', ?, ?, 99999, now(), now())
                """, TENANT, host, port == null ? 5432 : port)).hasMessageContaining(constraint);
    }

    /**
     * 断言凭据插入被指定约束拒。
     *
     * @param constraint   约束名
     * @param connectionId 连接标识
     * @param secret       密文
     */
    private void 断言被拒(String constraint, long connectionId, String secret) {
        assertThatThrownBy(() -> 直插凭据(TENANT, connectionId, secret))
                .hasMessageContaining(constraint);
    }

    /**
     * 断言历史插入被状态形状约束拒。
     *
     * @param connectionId 连接标识
     * @param status       状态
     * @param rule         规则号（可空）
     * @param rowCount     行数（可空）
     * @param elapsed      耗时（可空）
     */
    private void 断言历史被拒(
            long connectionId, String status, String rule, Integer rowCount, Long elapsed) {
        assertThatThrownBy(() -> 直插历史(TENANT, connectionId, status, rule, rowCount, elapsed))
                .hasMessageContaining("ck_database_query_history_status_shape");
    }

    /**
     * 经仓储建一条完整「连接 + 凭据」对（三步序）。
     *
     * @param name 名称
     * @return 连接主键
     */
    private long 建完整对(String name) {
        long connectionId = connectionRepository.reserveNextId();
        DatabaseCredential credential = credentialRepository.insert(new DatabaseCredential(
                TENANT, connectionId, new CredentialUsername("nexora_ro"), "v1:QUJD", "v1",
                "tester", AT));
        DatabaseConnection pending = new DatabaseConnection(
                TENANT, new ConnectionName(name), DatabaseKind.POSTGRESQL,
                new HostName("db.example.com"), new PortNumber(5432), new DatabaseName("shop"),
                ConnectionParams.empty(), null, credential.id(), "tester", AT);
        return connectionRepository.insertWithReservedId(pending, connectionId).id();
    }
}
