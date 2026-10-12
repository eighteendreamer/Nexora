package com.nexora.database.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * M17 值对象与枚举的不变式（{@code 09-test-plan.md} §3.2/§3.3 的核心组）。
 *
 * <p>⚠️ 重点组的判据：这些形状**同时**由库层 CHECK 兜底（{@code 03} §三 的对账表）——
 * 本类验的是**应用层先拦、且报对方向的错误码**。
 */
class DatabaseValueObjectsTest {

    @Nested
    @DisplayName("ConnectionName")
    class 连接名 {

        @Test
        void 合法含中文与长度边界() {
            assertThat(new ConnectionName("主库").value()).isEqualTo("主库");
            assertThat(new ConnectionName("  a-b_1  ").value()).isEqualTo("a-b_1");
            assertThat(new ConnectionName("a".repeat(64)).value()).hasSize(64);
        }

        @Test
        void 空与超长与控制字符拒绝() {
            assertThatThrownBy(() -> new ConnectionName("  ")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new ConnectionName("a".repeat(65)))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("64");
            assertThatThrownBy(() -> new ConnectionName("x\u0001y"))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("控制字符");
        }
    }

    @Nested
    @DisplayName("⚠️ HostName —— 注入面的第一道闸（01 D103）")
    class 主机名 {

        @Test
        void 合法形状含IPv4与IPv6字面量() {
            assertThat(new HostName("db.example.com").value()).isEqualTo("db.example.com");
            assertThat(new HostName("10.0.0.8").value()).isEqualTo("10.0.0.8");
            assertThat(new HostName("::1").value()).isEqualTo("::1");
            assertThat(new HostName("[::1]").value()).isEqualTo("[::1]");
        }

        @Test
        void 注入字符全拒() {
            // ⚠️ 这是 JDBC URL 攻击（BlackHat EU 2019 / CVE-2022-44645）的最短入口
            assertThatThrownBy(() -> new HostName("db?options=-c"))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("注入");
            assertThatThrownBy(() -> new HostName("db host")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new HostName("db/x")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new HostName("db\u0000x")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new HostName(" ")).isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("PortNumber")
    class 端口 {

        @Test
        void 边界与越界() {
            assertThat(new PortNumber(1).value()).isEqualTo(1);
            assertThat(new PortNumber(65535).value()).isEqualTo(65535);
            assertThatThrownBy(() -> new PortNumber(0)).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new PortNumber(65536)).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new PortNumber(-1)).isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("DatabaseName")
    class 库名 {

        @Test
        void 合法与拒绝形状() {
            assertThat(new DatabaseName("shop").value()).isEqualTo("shop");
            assertThatThrownBy(() -> new DatabaseName("  ")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new DatabaseName("a\"b")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new DatabaseName("a b")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new DatabaseName("a".repeat(64))).isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("⚠️ SqlText —— 字节口径与库层同一把尺（09 §九 第 6 条）")
    class SQL原文 {

        @Test
        void 恰好65536字节放行() {
            SqlText text = new SqlText("a".repeat(65_536));
            assertThat(text.value()).hasSize(65_536);
        }

        @Test
        void 多一个字节拒绝() {
            assertThatThrownBy(() -> new SqlText("a".repeat(65_537)))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("65536");
        }

        @Test
        void 中文按字节算而不是按字符算() {
            // 22_000 个中文字符 = 66_000 字节 > 65536 —— 字符数远没到上限，但必须拒
            String chinese = "注".repeat(22_000);
            assertThat(chinese.length()).isLessThan(65_536);
            assertThatThrownBy(() -> new SqlText(chinese))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("字节");
        }

        @Test
        void 空白不在这里拦_归检查器R2() {
            assertThat(new SqlText("   ").value()).isEqualTo("   ");
        }
    }

    @Nested
    @DisplayName("枚举与账号名")
    class 枚举与账号 {

        @Test
        void kind的默认端口与展示名() {
            assertThat(DatabaseKind.POSTGRESQL.defaultPort()).isEqualTo(5432);
            assertThat(DatabaseKind.MYSQL.defaultPort()).isEqualTo(3306);
            assertThat(DatabaseKind.POSTGRESQL.displayName()).isEqualTo("PostgreSQL");
            assertThat(DatabaseKind.values()).hasSize(2); // 驱动白名单=本枚举（00 D2）
        }

        @Test
        void 账号名形状() {
            assertThat(new CredentialUsername("nexora_m17_ro").value()).isEqualTo("nexora_m17_ro");
            assertThatThrownBy(() -> new CredentialUsername(" ")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new CredentialUsername("a\"b")).isInstanceOf(NexoraException.class);
        }

        @Test
        void 连接状态恰好两态() {
            assertThat(ConnectionStatus.values()).hasSize(2);
        }
    }
}
