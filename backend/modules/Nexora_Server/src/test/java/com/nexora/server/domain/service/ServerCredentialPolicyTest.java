package com.nexora.server.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.domain.model.CredentialType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@link ServerCredentialPolicy} 的单元测试（{@code 09-test-plan.md} §2.3）。
 *
 * <h2>⚠️ 指纹的期望值来自<u>真实的 {@code ssh-keygen} 输出</u></h2>
 * <p>本文件里的公钥与指纹是<strong>用 {@code ssh-keygen} 现生成并实测</strong>的：
 * <pre>
 *   $ ssh-keygen -t ed25519 -N "" -C "fixture" -f ./fix
 *   $ cat fix.pub
 *   ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIHKptMLjLTzXwn0LQCud5aXTOljNqRN/4N9tLzyqKgMZ fixture
 *   $ ssh-keygen -lf fix.pub
 *   256 SHA256:AHkVcQZrs5Q3GX4C/sJBVaXIAO9QKip/HZjsPqU4bF8 fixture (ED25519)
 * </pre>
 *
 * <p><strong>为什么不用 {@code Base64.getEncoder().encodeToString(new byte[32])} 造期望值</strong>：
 * 那会产出 44 字符（带 {@code =}），而真实的 OpenSSH 指纹是 <strong>43</strong>。
 * 用它造期望值会让<strong>测试与实现共享同一个错误假设</strong> ——
 * 而本模块的第一版<strong>正是这样写的，测试全绿，而真实指纹会被拒</strong>。
 * 这与 MEMORY §1.3「两处写同样的内容不构成交叉验证」是同一形态。
 *
 * <p><strong>唯一的独立证据是外部工具的输出。</strong>
 */
class ServerCredentialPolicyTest {

    /** 真实公钥（由 {@code ssh-keygen} 生成）。 */
    private static final String REAL_PUBLIC_KEY =
            "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIHKptMLjLTzXwn0LQCud5aXTOljNqRN/4N9tLzyqKgMZ fixture";

    /** 上面对应公钥的<strong>真实指纹</strong>（43 字符，无 {@code =}）。 */
    private static final String REAL_FINGERPRINT = "AHkVcQZrs5Q3GX4C/sJBVaXIAO9QKip/HZjsPqU4bF8";

    /** 真实私钥的 PEM 头。 */
    private static final String REAL_PRIVATE_KEY =
            "-----BEGIN OPENSSH PRIVATE KEY-----\n"
                    + "b3BlbnNzaC1rZXktdjEAAAAABG5vbmUAAAAEbm9uZQAAAAAAAAABAAAAMwAAAAtzc2gtZW\n"
                    + "QyNTUxOQAAACAco6GZx0WKRJfzTX5fVP0Y0Xk1fFqYT6zXfTX5fVP0Y0AAAAJg==\n"
                    + "-----END OPENSSH PRIVATE KEY-----";

    @Nested
    @DisplayName("指纹计算（⚠️ 用真实 ssh-keygen 输出校准）")
    class FingerprintTest {

        @Test
        @DisplayName("⚠️ 真实公钥 → 真实指纹（43 字符，与 ssh-keygen -lf 逐字一致）")
        void 真实公钥的指纹() {
            String fingerprint = ServerCredentialPolicy.fingerprintOf(REAL_PUBLIC_KEY);

            assertThat(fingerprint)
                    .as("必须与 `ssh-keygen -lf fix.pub` 的输出一致")
                    .isEqualTo(REAL_FINGERPRINT);
            assertThat(fingerprint).as("OpenSSH 格式不带 '=' 填充").doesNotContain("=");
            assertThat(fingerprint).hasSize(43);
        }

        @Test
        @DisplayName("带注释与不带注释得到同一个指纹")
        void 注释不影响指纹() {
            String withoutComment =
                    "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIHKptMLjLTzXwn0LQCud5aXTOljNqRN/4N9tLzyqKgMZ";

            assertThat(ServerCredentialPolicy.fingerprintOf(withoutComment))
                    .isEqualTo(REAL_FINGERPRINT);
        }

        @Test
        @DisplayName("前导/尾随空白被容忍（用户粘贴时常带）")
        void 空白被容忍() {
            assertThat(ServerCredentialPolicy.fingerprintOf("  " + REAL_PUBLIC_KEY + "  \n"))
                    .isEqualTo(REAL_FINGERPRINT);
        }

        @Test
        @DisplayName("⚠️ 不同的公钥得到不同的指纹（防「实现返回常量」）")
        void 不同公钥不同指纹() {
            String another =
                    "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIJz+xnZFU3Fpp2ZfFpFtVzta0+dn+2M9+RQDWw1xuCBN";

            assertThat(ServerCredentialPolicy.fingerprintOf(another))
                    .isNotEqualTo(REAL_FINGERPRINT);
        }

        @ParameterizedTest
        @DisplayName("非法公钥被拒")
        @ValueSource(strings = {
            "",
            "   ",
            "not-a-key",
            "ssh-ed25519",
            "ssh-ed25519 !!!not-base64!!!",
            "unknown-alg AAAA"
        })
        void 非法公钥(String input) {
            assertThatThrownBy(() -> ServerCredentialPolicy.fingerprintOf(input))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("null 被拒")
        void null被拒() {
            assertThatThrownBy(() -> ServerCredentialPolicy.fingerprintOf(null))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("不支持的算法被拒（白名单之外）")
        void 不支持算法() {
            assertThatThrownBy(() -> ServerCredentialPolicy.fingerprintOf(
                    "ssh-dss AAAAB3NzaC1kc3MAAACB"))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("不支持的公钥算法");
        }
    }

    @Nested
    @DisplayName("明文格式校验")
    class PlaintextTest {

        @Test
        @DisplayName("SSH_KEY：含 PEM 头与 PRIVATE KEY 的合法")
        void 合法私钥() {
            ServerCredentialPolicy.requireValidPlaintext(
                    CredentialType.SSH_KEY, REAL_PRIVATE_KEY);
        }

        @Test
        @DisplayName("SSH_KEY：缺 PEM 头 / 是公钥 / 是证书 → 被拒")
        void 非法私钥() {
            assertThatThrownBy(() -> ServerCredentialPolicy.requireValidPlaintext(
                    CredentialType.SSH_KEY, "just-some-text"))
                    .as("缺 PEM 头")
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("PEM 头");

            assertThatThrownBy(() -> ServerCredentialPolicy.requireValidPlaintext(
                    CredentialType.SSH_KEY, "-----BEGIN PUBLIC KEY-----\nAAAA\n-----END PUBLIC KEY-----"))
                    .as("是公钥不是私钥")
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("私钥");

            assertThatThrownBy(() -> ServerCredentialPolicy.requireValidPlaintext(
                    CredentialType.SSH_KEY, "-----BEGIN CERTIFICATE-----\nAAAA\n-----END CERTIFICATE-----"))
                    .as("是证书")
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("PASSWORD：合法与边界")
        void 密码() {
            ServerCredentialPolicy.requireValidPlaintext(CredentialType.PASSWORD, "x");
            ServerCredentialPolicy.requireValidPlaintext(
                    CredentialType.PASSWORD, "P@ss\\word\"quoted\"");
            ServerCredentialPolicy.requireValidPlaintext(
                    CredentialType.PASSWORD, "a".repeat(512));
        }

        @Test
        @DisplayName("PASSWORD：空 / 超长 / null 被拒")
        void 非法密码() {
            assertThatThrownBy(() -> ServerCredentialPolicy.requireValidPlaintext(
                    CredentialType.PASSWORD, ""))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> ServerCredentialPolicy.requireValidPlaintext(
                    CredentialType.PASSWORD, null))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> ServerCredentialPolicy.requireValidPlaintext(
                    CredentialType.PASSWORD, "a".repeat(513)))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("类型为 null / 明文为空被拒")
        void 参数缺失() {
            assertThatThrownBy(() -> ServerCredentialPolicy.requireValidPlaintext(null, "x"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> ServerCredentialPolicy.requireValidPlaintext(
                    CredentialType.SSH_KEY, null))
                    .isInstanceOf(NexoraException.class);
        }
    }

    @Nested
    @DisplayName("fingerprintOfBlob")
    class BlobTest {

        @Test
        @DisplayName("对空 blob 也能算（不抛错）—— 校验由调用方做")
        void 空blob() {
            String fingerprint = ServerCredentialPolicy.fingerprintOfBlob(new byte[0]);

            assertThat(fingerprint).hasSize(43);
            assertThat(fingerprint)
                    .as("空输入的 SHA-256 是固定值")
                    .isEqualTo("47DEQpj8HBSa+/TImW+5JCeuQeRkm5NMpJWZG3hSuFU");
        }
    }
}
