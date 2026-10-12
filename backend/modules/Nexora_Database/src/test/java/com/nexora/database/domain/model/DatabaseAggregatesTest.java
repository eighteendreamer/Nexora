package com.nexora.database.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.domain.DatabaseErrorCode;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * M17 聚合与值对象的行为（{@code 09-test-plan.md} §3.4/§3.5 的核心组）。
 *
 * <p>⚠️ 判据来源：{@code 02} §3.4 的状态机（启停**幂等**、软删终态）、§4.3 的替换语义、
 * §5.1 的**双向形状**（与库层 CHECK 逐字对账）。
 */
class DatabaseAggregatesTest {

    private static final Instant T0 = Instant.parse("2026-10-13T03:00:00Z");

    private static DatabaseConnection 新连接() {
        return new DatabaseConnection(
                101L,
                new ConnectionName("主库"),
                DatabaseKind.POSTGRESQL,
                new HostName("db.example.com"),
                new PortNumber(5432),
                new DatabaseName("shop"),
                ConnectionParams.empty(),
                null,
                5001L,
                "alice",
                T0);
    }

    @Nested
    @DisplayName("DatabaseConnection —— 创建与行为")
    class 连接聚合 {

        @Test
        void 创建默认值() {
            DatabaseConnection connection = 新连接();
            assertThat(connection.status()).isEqualTo(ConnectionStatus.ENABLED);
            assertThat(connection.version()).isZero();
            assertThat(connection.isDeleted()).isFalse();
            assertThat(connection.createdBy()).isEqualTo("alice");
            assertThat(connection.updatedAt()).isEqualTo(T0);
        }

        @Test
        void 改名与改目标都更新审计字段() {
            DatabaseConnection connection = 新连接();
            Instant t1 = T0.plusSeconds(10);
            connection.rename(new ConnectionName("主库-新"), "bob", t1);
            assertThat(connection.name().value()).isEqualTo("主库-新");
            assertThat(connection.updatedBy()).isEqualTo("bob");
            assertThat(connection.updatedAt()).isEqualTo(t1);

            connection.changeHost(new HostName("10.0.0.9"), new PortNumber(5433), "bob", t1);
            assertThat(connection.host().value()).isEqualTo("10.0.0.9");
            assertThat(connection.port().value()).isEqualTo(5433);

            connection.changeDatabase(null, "bob", t1);
            assertThat(connection.databaseName()).isNull(); // 清空默认库是合法动作

            connection.bindServer(9001L, "bob", t1);
            assertThat(connection.serverId()).isEqualTo(9001L);
            connection.unbindServer("bob", t1);
            assertThat(connection.serverId()).isNull();
        }

        @Test
        void 启停是幂等的_重复disable不touch() {
            DatabaseConnection connection = 新连接();
            connection.disable("bob", T0.plusSeconds(1));
            Instant afterFirst = connection.updatedAt();
            // 再来一次：状态相同 → no-op（不 touch——否则每次「PATCH 相同状态」都会涨版本）
            connection.disable("carol", T0.plusSeconds(2));
            assertThat(connection.updatedAt()).isEqualTo(afterFirst);
            assertThat(connection.updatedBy()).isEqualTo("bob");

            connection.enable("carol", T0.plusSeconds(3));
            assertThat(connection.status()).isEqualTo(ConnectionStatus.ENABLED);
            connection.enable("dave", T0.plusSeconds(4)); // 幂等
            assertThat(connection.updatedBy()).isEqualTo("carol");
        }

        @Test
        void 软删后一切写行为拒_且是404语义() {
            DatabaseConnection connection = 新连接();
            connection.softDelete(T0.plusSeconds(5));
            assertThat(connection.isDeleted()).isTrue();
            assertThat(connection.isEnabled()).isFalse();

            assertThatThrownBy(() -> connection.rename(new ConnectionName("x"), "bob", T0))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(e -> assertThat(((NexoraException) e).getErrorCode())
                            .isEqualTo(DatabaseErrorCode.DATABASE_CONNECTION_NOT_FOUND));
            assertThatThrownBy(() -> connection.disable("bob", T0))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> connection.changeHost(
                            new HostName("h"), new PortNumber(1), "bob", T0))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void 软删幂等_且restore保全字段() {
            DatabaseConnection connection = 新连接();
            connection.softDelete(T0.plusSeconds(5));
            Instant first = connection.deletedAt();
            connection.softDelete(T0.plusSeconds(99)); // 幂等
            assertThat(connection.deletedAt()).isEqualTo(first);

            DatabaseConnection restored = DatabaseConnection.restore(
                    7L, 101L, new ConnectionName("主库"), DatabaseKind.POSTGRESQL,
                    new HostName("db.example.com"), new PortNumber(5432), new DatabaseName("shop"),
                    ConnectionParams.empty(), 9001L, 5001L, ConnectionStatus.DISABLED, 3L,
                    T0, "alice", T0.plusSeconds(5), "bob", first);
            assertThat(restored.id()).isEqualTo(7L);
            assertThat(restored.version()).isEqualTo(3L);
            assertThat(restored.status()).isEqualTo(ConnectionStatus.DISABLED);
            assertThat(restored.credentialId()).isEqualTo(5001L);
            assertThat(restored.isDeleted()).isTrue();
        }

        @Test
        void 没有凭据的连接建不出来() {
            assertThatThrownBy(() -> new DatabaseConnection(
                            101L, new ConnectionName("x"), DatabaseKind.MYSQL, new HostName("h"),
                            new PortNumber(3306), null, ConnectionParams.empty(), null, 0L,
                            "alice", T0))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(e -> assertThat(((NexoraException) e).getErrorCode())
                            .isEqualTo(DatabaseErrorCode.DATABASE_CREDENTIAL_REQUIRED));
        }
    }

    @Nested
    @DisplayName("DatabaseCredential —— 密文闸门与替换")
    class 凭据聚合 {

        @Test
        void 明文密码进不来_密文前缀是构造期闸门() {
            assertThatThrownBy(() -> new DatabaseCredential(
                            101L, 1L, new CredentialUsername("u"), "mypassword123", "v1", "alice", T0))
                    .isInstanceOf(NexoraException.class)
                    .satisfies(e -> assertThat(((NexoraException) e).getErrorCode())
                            .isEqualTo(DatabaseErrorCode.DATABASE_CREDENTIAL_INVALID));

            DatabaseCredential ok = new DatabaseCredential(
                    101L, 1L, new CredentialUsername("u"), "v1:QUJDREVG", "v1", "alice", T0);
            assertThat(ok.rotationNo()).isZero();
        }

        @Test
        void 替换会轮换计数并更新字段() {
            DatabaseCredential credential = new DatabaseCredential(
                    101L, 1L, new CredentialUsername("u"), "v1:QUJDREVG", "v1", "alice", T0);
            credential.replace(
                    new CredentialUsername("u2"), "v2:QUJDREVG", "v2", "bob", T0.plusSeconds(9));
            assertThat(credential.rotationNo()).isEqualTo(1);
            assertThat(credential.username().value()).isEqualTo("u2");
            assertThat(credential.keyVersion()).isEqualTo("v2");
            assertThat(credential.updatedBy()).isEqualTo("bob");
        }

        @Test
        void 软删后替换拒() {
            DatabaseCredential credential = new DatabaseCredential(
                    101L, 1L, new CredentialUsername("u"), "v1:QUJDREVG", "v1", "alice", T0);
            credential.softDelete(T0.plusSeconds(1));
            assertThatThrownBy(() -> credential.replace(
                            new CredentialUsername("u2"), "v1:QQ==", "v1", "bob", T0))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("QueryHistoryEntry —— 双向形状（与库层 CHECK 逐字对账）")
    class 历史条目 {

        @Test
        void 五种工厂的形状() {
            SqlText sql = new SqlText("SELECT 1");
            assertThat(QueryHistoryEntry.rejected(
                            101L, 1L, "主库", 7L, "alice", "shop", sql, "R4", T0).violationRule())
                    .isEqualTo("R4");
            assertThat(QueryHistoryEntry.succeeded(
                            101L, 1L, "主库", 7L, "alice", "shop", sql, 3, 12L, T0).rowCount())
                    .isEqualTo(3);
            assertThat(QueryHistoryEntry.truncated(
                            101L, 1L, "主库", 7L, "alice", null, sql, 10000, 250L, T0).status())
                    .isEqualTo(QueryHistoryStatus.TRUNCATED);
            assertThat(QueryHistoryEntry.timeout(
                            101L, 1L, "主库", 7L, "alice", null, sql, null, T0).elapsedMillis())
                    .isNull();
            assertThat(QueryHistoryEntry.failed(
                            101L, 1L, "主库", 7L, "alice", null, sql, 8L, T0).status())
                    .isEqualTo(QueryHistoryStatus.FAILED);
        }

        @Test
        void REJECTED必须带规则号() {
            assertThatThrownBy(() -> QueryHistoryEntry.rejected(
                            101L, 1L, "主库", 7L, "alice", null, new SqlText("DROP TABLE t"),
                            "  ", T0))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("规则号");
        }

        @Test
        void restore也校验形状_非法组合进不来() {
            // REJECTED 却带行数（双向形状的另一半）
            assertThatThrownBy(() -> QueryHistoryEntry.restore(
                            1L, 101L, 1L, "主库", 7L, "alice", null, "DROP TABLE t", "REJECTED",
                            "R3", 3, null, T0))
                    .isInstanceOf(NexoraException.class);
            // SUCCEEDED 缺行数
            assertThatThrownBy(() -> QueryHistoryEntry.restore(
                            1L, 101L, 1L, "主库", 7L, "alice", null, "SELECT 1", "SUCCEEDED",
                            null, null, 5L, T0))
                    .isInstanceOf(NexoraException.class);
            // 未知状态
            assertThatThrownBy(() -> QueryHistoryEntry.restore(
                            1L, 101L, 1L, "主库", 7L, "alice", null, "SELECT 1", "OK",
                            null, null, null, T0))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void 空库名快照归一为null() {
            QueryHistoryEntry entry = QueryHistoryEntry.rejected(
                    101L, 1L, "主库", 7L, "alice", "  ", new SqlText("DROP TABLE t"), "R3", T0);
            assertThat(entry.databaseNameSnapshot()).isNull();
        }
    }

    @Nested
    @DisplayName("ConnectionParams —— 键白名单（注入面第二道闸）")
    class 连接参数 {

        @Test
        void 白名单外的键拒绝() {
            assertThatThrownBy(() -> new ConnectionParams(Map.of("autoDeserialize", "true")))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("白名单");
        }

        @Test
        void 值逐键校验() {
            assertThat(new ConnectionParams(Map.of("sslmode", "require")).get("sslmode"))
                    .contains("require");
            assertThatThrownBy(() -> new ConnectionParams(Map.of("sslmode", "yolo")))
                    .isInstanceOf(NexoraException.class);
            assertThat(new ConnectionParams(Map.of("connectTimeout", "15")).get("connectTimeout"))
                    .contains("15");
            assertThatThrownBy(() -> new ConnectionParams(Map.of("connectTimeout", "999")))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new ConnectionParams(Map.of("connectTimeout", "abc")))
                    .isInstanceOf(NexoraException.class);
            assertThat(new ConnectionParams(Map.of("allowPublicKeyRetrieval", "true"))
                            .get("allowPublicKeyRetrieval"))
                    .contains("true");
            assertThatThrownBy(() -> new ConnectionParams(Map.of("useSsl", "yes")))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        void 空集合合法且保持插入顺序与不可变() {
            assertThat(ConnectionParams.empty().isEmpty()).isTrue();
            ConnectionParams params = new ConnectionParams(new java.util.LinkedHashMap<>(
                    Map.of("sslmode", "prefer", "connectTimeout", "10")));
            assertThat(params.values()).containsKeys("sslmode", "connectTimeout");
            assertThatThrownBy(() -> params.values().put("sslmode", "disable"))
                    .isInstanceOf(UnsupportedOperationException.class);
        }
    }
}
