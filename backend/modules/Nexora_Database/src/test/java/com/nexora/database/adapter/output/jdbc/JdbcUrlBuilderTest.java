package com.nexora.database.adapter.output.jdbc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.database.domain.model.ColumnKind;
import com.nexora.database.domain.model.ConnectionParams;
import com.nexora.database.domain.model.DatabaseAccessSpec;
import com.nexora.database.domain.model.DatabaseKind;
import com.nexora.database.domain.model.DatabaseName;
import com.nexora.database.domain.model.HostName;
import com.nexora.database.domain.model.PortNumber;
import java.sql.Types;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * JDBC 适配器的**纯函数部分**（{@code 09-test-plan.md} §3.2 的核心组）：
 * URL 构造形状 / 密码打码 / JDBC 类型映射。
 *
 * <p>⚠️ 需要真库的部分（初始化包 / 限额 / 只读拒写）在集成测试里（{@code 09} §4.3）——
 * 本类只钉「不接网络就能钉死」的形状。
 */
class JdbcUrlBuilderTest {

    private static DatabaseAccessSpec spec(
            DatabaseKind kind, String host, int port, String database, Map<String, String> params) {
        return new DatabaseAccessSpec(
                kind,
                new HostName(host),
                new PortNumber(port),
                database == null ? null : new DatabaseName(database),
                new ConnectionParams(params),
                "tester",
                "secret-password");
    }

    @Nested
    @DisplayName("JdbcUrlBuilder —— 唯一拼接处（01 D103）")
    class Url形状 {

        @Test
        void PG基础形状与参数映射() {
            assertThat(JdbcUrlBuilder.build(
                            spec(DatabaseKind.POSTGRESQL, "db.example.com", 5432, "shop", Map.of())))
                    .isEqualTo("jdbc:postgresql://db.example.com:5432/shop");

            assertThat(JdbcUrlBuilder.build(spec(
                            DatabaseKind.POSTGRESQL, "10.0.0.8", 5432, "shop",
                            Map.of("sslmode", "require", "connectTimeout", "15"))))
                    .isEqualTo("jdbc:postgresql://10.0.0.8:5432/shop?sslmode=require&connectTimeout=15");
        }

        @Test
        void PG无默认库时路径为空() {
            assertThat(JdbcUrlBuilder.build(
                            spec(DatabaseKind.POSTGRESQL, "h", 5432, null, Map.of())))
                    .isEqualTo("jdbc:postgresql://h:5432/");
        }

        @Test
        void MySQL明文连接默认补明文取键() {
            assertThat(JdbcUrlBuilder.build(
                            spec(DatabaseKind.MYSQL, "mysql.example.com", 3306, "report", Map.of())))
                    .isEqualTo("jdbc:mariadb://mysql.example.com:3306/report?allowPublicKeyRetrieval=true");
        }

        @Test
        void MySQL要求TLS时不补明文取键() {
            assertThat(JdbcUrlBuilder.build(spec(
                            DatabaseKind.MYSQL, "h", 3306, "d", Map.of("useSsl", "true"))))
                    .isEqualTo("jdbc:mariadb://h:3306/d?useSsl=true");
        }

        @Test
        void 显式设置优先于受控默认() {
            assertThat(JdbcUrlBuilder.build(spec(
                            DatabaseKind.MYSQL, "h", 3306, "d",
                            Map.of("allowPublicKeyRetrieval", "false"))))
                    .isEqualTo("jdbc:mariadb://h:3306/d?allowPublicKeyRetrieval=false");
        }
    }

    @Nested
    @DisplayName("DatabaseAccessSpec —— 明文生命周期最短 + toString 打码")
    class 规格打码 {

        @Test
        void toString绝不输出明文密码() {
            String text = spec(DatabaseKind.POSTGRESQL, "h", 5432, "d", Map.of()).toString();
            assertThat(text).doesNotContain("secret-password");
            assertThat(text).contains("plainPassword=***");
        }

        @Test
        void 账号与密码必填() {
            assertThatThrownBy(() -> new DatabaseAccessSpec(
                            DatabaseKind.MYSQL, new HostName("h"), new PortNumber(3306), null,
                            ConnectionParams.empty(), " ", "p"))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new DatabaseAccessSpec(
                            DatabaseKind.MYSQL, new HostName("h"), new PortNumber(3306), null,
                            ConnectionParams.empty(), "u", null))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("ColumnKind —— JDBC Types 映射（02 §6.4）")
    class 类型映射 {

        @Test
        void 六个档位的代表类型() {
            assertThat(ColumnKind.ofJdbcType(Types.INTEGER)).isEqualTo(ColumnKind.NUMBER);
            assertThat(ColumnKind.ofJdbcType(Types.NUMERIC)).isEqualTo(ColumnKind.NUMBER);
            assertThat(ColumnKind.ofJdbcType(Types.VARCHAR)).isEqualTo(ColumnKind.TEXT);
            assertThat(ColumnKind.ofJdbcType(Types.TIMESTAMP)).isEqualTo(ColumnKind.DATETIME);
            assertThat(ColumnKind.ofJdbcType(Types.TIMESTAMP_WITH_TIMEZONE))
                    .isEqualTo(ColumnKind.DATETIME);
            assertThat(ColumnKind.ofJdbcType(Types.BOOLEAN)).isEqualTo(ColumnKind.BOOLEAN);
            assertThat(ColumnKind.ofJdbcType(Types.BIT)).isEqualTo(ColumnKind.BOOLEAN);
            assertThat(ColumnKind.ofJdbcType(Types.BLOB)).isEqualTo(ColumnKind.BINARY);
            assertThat(ColumnKind.ofJdbcType(Types.ARRAY)).isEqualTo(ColumnKind.OTHER);
            assertThat(ColumnKind.ofJdbcType(Types.OTHER)).isEqualTo(ColumnKind.OTHER);
        }
    }

    @Nested
    @DisplayName("JdbcDriverRegistry —— 驱动白名单")
    class 驱动白名单 {

        @Test
        void 恰好两个家族且类名固定() {
            assertThat(DatabaseKind.values()).hasSize(2);
            assertThat(JdbcDriverRegistry.driverClass(DatabaseKind.POSTGRESQL))
                    .isEqualTo("org.postgresql.Driver");
            assertThat(JdbcDriverRegistry.driverClass(DatabaseKind.MYSQL))
                    .isEqualTo("org.mariadb.jdbc.Driver");
        }
    }
}
