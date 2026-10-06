package com.nexora.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 值对象的单元测试（{@code 09-test-plan.md} §2.2，用例 31–60）。
 *
 * <p>每个值对象都覆盖<strong>三个方向</strong>：
 * <strong>合法</strong>、<strong>边界</strong>、<strong>非法</strong>。
 * 只测合法值会让「校验根本没生效」的实现全绿 ——
 * 而值对象的价值<strong>全部</strong>在拒绝非法输入上。
 */
class ServerValueObjectsTest {

    @Nested
    @DisplayName("HostAddress（02-domain-model D2：不做 DNS 解析）")
    class HostAddressTest {

        @ParameterizedTest
        @DisplayName("合法地址：IPv4 / IPv6（带方括号）/ 域名")
        @ValueSource(strings = {
            "10.0.0.1", "255.255.255.255", "0.0.0.0",
            "[::1]", "[2001:db8::1]", "[fe80::1]",
            "example.com", "prod-web-01", "a.b.c.d.example.com"
        })
        void 合法地址(String value) {
            assertThat(new HostAddress(value).value()).isEqualTo(value);
        }

        @ParameterizedTest
        @DisplayName("非法地址：越界 IPv4 / 前导零 / 空 / 坏域名")
        @ValueSource(strings = {
            "999.999.999.999", "256.1.1.1", "1.2.3",
            "01.2.3.4",
            "::1",
            "-bad.com", "bad-.com", "a..b",
            "has space.com"
        })
        void 非法地址(String value) {
            assertThatThrownBy(() -> new HostAddress(value))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("空 / null / 超长被拒")
        void 空与超长() {
            assertThatThrownBy(() -> new HostAddress(null)).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new HostAddress("")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new HostAddress("   ")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new HostAddress("a".repeat(254) + ".com"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 值对象会 trim（用户从别处粘贴常带空格）")
        void 会trim() {
            assertThat(new HostAddress("  10.0.0.1  ").value()).isEqualTo("10.0.0.1");
        }

        @Test
        @DisplayName("⚠️ isLiteral 对云元数据地址返回 true 且**不发网络请求**")
        void 不做DNS解析() {
            HostAddress metadata = new HostAddress("169.254.169.254");

            // ⚠️ 这两条断言合起来守的是 D2：
            //    ① 它被识别为「字面量」；
            //    ② 构造与判断都**没有触发任何解析**（否则这个用例会因超时而慢）
            //    若实现里加了 DNS 解析，"169.254.169.254" 会被反解成域名 → ① 失败
            assertThat(metadata.isLiteral()).isTrue();
            assertThat(metadata.value()).isEqualTo("169.254.169.254");

            assertThat(new HostAddress("example.com").isLiteral()).isFalse();
            assertThat(new HostAddress("[::1]").isLiteral()).isTrue();
        }
    }

    @Nested
    @DisplayName("SshUser（02-domain-model D4：防参数注入）")
    class SshUserTest {

        @ParameterizedTest
        @DisplayName("合法用户名")
        @ValueSource(strings = {"root", "deploy", "app-user", "user_1", "u"})
        void 合法(String value) {
            assertThat(new SshUser(value).value()).isEqualTo(value);
        }

        @Test
        @DisplayName("⚠️ 以 - 开头被拒（防参数注入 —— 本组最重要的一条）")
        void 拒绝短横线开头() {
            assertThatThrownBy(() -> new SshUser("-oProxyCommand=x"))
                    .as("经典 SSH 参数注入")
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new SshUser("-"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new SshUser("--help"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("空 / 超长 / 含空白 / 含控制字符被拒")
        void 其它非法() {
            assertThatThrownBy(() -> new SshUser(null)).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new SshUser("")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new SshUser("a".repeat(65))).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new SshUser("has space")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new SshUser("has\ttab")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new SshUser("has\nnewline")).isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("SshPort")
    class SshPortTest {

        @Test
        @DisplayName("边界：1 与 65535 合法")
        void 边界合法() {
            assertThat(new SshPort(1).value()).isEqualTo(1);
            assertThat(new SshPort(65535).value()).isEqualTo(65535);
            assertThat(new SshPort(22).value()).isEqualTo(22);
        }

        @Test
        @DisplayName("越界：0 与 65536 被拒")
        void 越界() {
            assertThatThrownBy(() -> new SshPort(0)).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new SshPort(65536)).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new SshPort(-1)).isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ orDefault 只对 null 给默认值 —— 显式传 0 仍然被拒")
        void 默认值只对null() {
            assertThat(SshPort.orDefault(null)).isEqualTo(SshPort.DEFAULT);
            assertThat(SshPort.DEFAULT.value()).isEqualTo(22);
            // ⚠️ 这条守的是「不在构造器里给默认值」——
            //    否则「显式传 0」会被静默当成 22
            assertThatThrownBy(() -> SshPort.orDefault(0))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("ServerName / CredentialName")
    class NameTest {

        @Test
        @DisplayName("边界：1 与 128 字符合法")
        void 服务器名边界() {
            assertThat(new ServerName("a").value()).isEqualTo("a");
            assertThat(new ServerName("a".repeat(128)).value()).hasSize(128);
        }

        @Test
        @DisplayName("空 / 超长 / 控制字符被拒")
        void 服务器名非法() {
            assertThatThrownBy(() -> new ServerName(null)).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new ServerName("")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new ServerName("   ")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new ServerName("a".repeat(129)))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new ServerName("bad\u0000name"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("凭据名上限 64（比服务器名短）")
        void 凭据名边界() {
            assertThat(new CredentialName("a".repeat(64)).value()).hasSize(64);
            assertThatThrownBy(() -> new CredentialName("a".repeat(65)))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new CredentialName(""))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("CommandText（含脱敏摘要）")
    class CommandTextTest {

        @Test
        @DisplayName("边界：4096 合法 / 4097 被拒")
        void 长度边界() {
            assertThat(new CommandText("a".repeat(4096)).value()).hasSize(4096);
            assertThatThrownBy(() -> new CommandText("a".repeat(4097)))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("空 / 仅空白被拒")
        void 空命令() {
            assertThatThrownBy(() -> new CommandText(null)).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new CommandText("")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new CommandText("   ")).isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new CommandText("\t\n"))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 不 trim（heredoc 的缩进有意义）")
        void 不trim() {
            assertThat(new CommandText("  ls -la  ").value()).isEqualTo("  ls -la  ");
        }

        @Test
        @DisplayName("⚠️ 摘要把疑似凭据打码")
        void 脱敏摘要() {
            assertThat(new CommandText("mysql -uroot -pSecret123 -e 'select 1'").digest())
                    .doesNotContain("Secret123")
                    .contains("***");

            assertThat(new CommandText("curl -H 'Authorization: Bearer abc123xyz' url").digest())
                    .doesNotContain("abc123xyz");

            assertThat(new CommandText("deploy --password=hunter2").digest())
                    .doesNotContain("hunter2");

            assertThat(new CommandText("export API_KEY=abcdef").digest())
                    .doesNotContain("abcdef");
        }

        @Test
        @DisplayName("⚠️ toString 返回摘要而不是全文（它会进日志）")
        void toString是摘要() {
            CommandText command = new CommandText("mysql -pSecret123");

            assertThat(command.toString()).doesNotContain("Secret123");
            assertThat(command.toString()).isEqualTo(command.digest());
        }

        @Test
        @DisplayName("长命令的摘要带省略号，短命令不带")
        void 摘要长度() {
            assertThat(new CommandText("ls").digest()).isEqualTo("ls");
            assertThat(new CommandText("a".repeat(100)).digest()).endsWith("...");
            assertThat(new CommandText("a".repeat(100)).digest().length())
                    .isLessThanOrEqualTo(128);
        }
    }

    @Nested
    @DisplayName("HostKeyFingerprint")
    class HostKeyFingerprintTest {

        /**
         * ⚠️ 一个**真实**的 OpenSSH 指纹（43 字符，**无 '=' 填充**）。
         *
         * <p>取自本机 {@code ssh-keygen -lf} 的实测输出：
         * <pre>
         *   $ ssh-keygen -lf nxtest.pub
         *   256 SHA256:1hI8EVsLFPmYs/yTfVpeUIp7WDIDYKish4f6tJ1MrEU calibrate (ED25519)
         * </pre>
         *
         * <p>⚠️ <strong>不能用 {@code Base64.getEncoder().encodeToString(new byte[32])}</strong> ——
         * 它产出 <strong>44</strong> 字符（带 '='），而真实的 OpenSSH 指纹是 <strong>43</strong>。
         * 用那个构造期望值会让**测试与实现共享同一个错误假设**（MEMORY §1.3）。
         */
        private static final String VALID = "1hI8EVsLFPmYs/yTfVpeUIp7WDIDYKish4f6tJ1MrEU";

        /** 同一指纹但**带 '=' 填充**（用户可能粘贴这种形式）。 */
        private static final String VALID_PADDED = VALID + "=";

        @Test
        @DisplayName("合法构造（真实指纹），display() 带 SHA256: 前缀且总长 50")
        void 合法() {
            HostKeyFingerprint fingerprint =
                    new HostKeyFingerprint("ssh-ed25519", VALID, java.time.Instant.now());

            assertThat(fingerprint.display()).isEqualTo("SHA256:" + VALID);
            // 7（"SHA256:"）+ 43 = 50
            assertThat(fingerprint.display()).hasSize(50);
        }

        @Test
        @DisplayName("⚠️ 带 '=' 填充的形式被接受，但**归一化去填充**")
        void 带填充被归一化() {
            HostKeyFingerprint fingerprint =
                    new HostKeyFingerprint("ssh-ed25519", VALID_PADDED, java.time.Instant.now());

            assertThat(fingerprint.sha256()).as("存的是去填充的形式").isEqualTo(VALID);
            assertThat(fingerprint.display()).isEqualTo("SHA256:" + VALID);
        }

        @Test
        @DisplayName("⚠️ 接受带 SHA256: 前缀的输入（用户从 ssh-keyscan 粘过来）")
        void 接受前缀() {
            HostKeyFingerprint fingerprint =
                    new HostKeyFingerprint("ssh-ed25519", "SHA256:" + VALID, java.time.Instant.now());

            assertThat(fingerprint.sha256()).isEqualTo(VALID);
            assertThat(fingerprint.display()).isEqualTo("SHA256:" + VALID);
        }

        @Test
        @DisplayName("长度不对 / 非 Base64 / 字段为空被拒")
        void 非法() {
            java.time.Instant now = java.time.Instant.now();
            assertThatThrownBy(() -> new HostKeyFingerprint("ssh-ed25519", "short", now))
                    .isInstanceOf(NexoraException.class);
            // ⚠️ 长度对（43）但**含非 Base64 字符** → 被拒
            assertThatThrownBy(() -> new HostKeyFingerprint(
                    "ssh-ed25519", "!".repeat(43), now))
                    .as("43 个 '!' 长度对但不是 Base64")
                    .isInstanceOf(NexoraException.class);
            // ⚠️ 长度对、是 Base64，但**解码后不是 32 字节**
            //    （40 个 'A' + '=' → 解码出 30 字节）
            assertThatThrownBy(() -> new HostKeyFingerprint(
                    "ssh-ed25519", "A".repeat(40), now))
                    .as("40 字符 → 解码 30 字节，不是 32")
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new HostKeyFingerprint("ssh-ed25519", "!!!not-base64!!!", now))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new HostKeyFingerprint("", VALID, now))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new HostKeyFingerprint("ssh-ed25519", null, now))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new HostKeyFingerprint("ssh-ed25519", VALID, null))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ matches 比较时**忽略算法**（换算法仍是同一次「密钥变更」）")
        void matches忽略算法() {
            java.time.Instant now = java.time.Instant.now();
            HostKeyFingerprint ed25519 = new HostKeyFingerprint("ssh-ed25519", VALID, now);
            HostKeyFingerprint rsa = new HostKeyFingerprint("rsa-sha2-512", VALID, now);

            // 另一个**真的不同**的 32 字节指纹
            byte[] different = new byte[32];
            java.util.Arrays.fill(different, (byte) 0x5A);
            HostKeyFingerprint other = new HostKeyFingerprint(
                    "ssh-ed25519", java.util.Base64.getEncoder().encodeToString(different), now);

            assertThat(other.sha256()).as("构造出来的确实不同").isNotEqualTo(VALID);

            assertThat(ed25519.matches(rsa))
                    .as("算法不同但指纹相同 → 视为同一密钥")
                    .isTrue();
            assertThat(ed25519.matches(null)).isFalse();
            assertThat(ed25519.matches(other)).as("不同指纹").isFalse();
        }
    }
}
