package com.nexora.server.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * 聚合的行为测试（{@code 09-test-plan.md} §2.6 与 §3.6）。
 *
 * <p>⚠️ 本文件的重点是 {@code Server} 的<strong>主机密钥行为</strong>：
 * 「自动接受变更」与「不校验」是等价的，
 * 因此<strong>只有「变更时不改写」这一条测试能区分「实现了 TOFU」与「实现了 no」</strong>。
 */
class ServerAggregateTest {

    /**
     * 造一个合法的 32 字节指纹。
     *
     * <p>⚠️ <strong>必须去 '=' 填充</strong> —— 真实的 OpenSSH 指纹是 43 字符，
     * 而 {@code Base64.getEncoder()} 产出 44。用后者会让测试**与实现共享错误假设**。
     *
     * @param seed 填充字节
     * @return 43 字符的指纹
     */
    private static String fingerprintOf(byte seed) {
        byte[] bytes = new byte[32];
        java.util.Arrays.fill(bytes, seed);
        return Base64.getEncoder().encodeToString(bytes).replace("=", "");
    }

    /** 造一个主机密钥。 */
    private static HostKeyFingerprint hostKey(byte seed) {
        return new HostKeyFingerprint("ssh-ed25519", fingerprintOf(seed), Instant.now());
    }

    /** 造一个服务器。 */
    private static Server server() {
        return new Server(
                1L,
                new ServerName("prod-web-01"),
                new HostAddress("10.0.0.11"),
                new SshPort(22),
                new SshUser("deploy"),
                ServerEnvironment.PROD,
                "主站前端集群");
    }

    @Nested
    @DisplayName("Server：在线状态只能被心跳改")
    class OnlineStatusTest {

        @Test
        @DisplayName("新建时是 UNKNOWN（还没测过）")
        void 新建是未知() {
            assertThat(server().onlineStatus()).isEqualTo(OnlineStatus.UNKNOWN);
            assertThat(server().onlineStatus().isProbed()).isFalse();
        }

        @Test
        @DisplayName("心跳成功 → ONLINE；失败 → OFFLINE")
        void 心跳改状态() {
            Server server = server();
            Instant now = Instant.now();

            server.recordHeartbeat(true, now);
            assertThat(server.onlineStatus()).isEqualTo(OnlineStatus.ONLINE);
            assertThat(server.lastSeenAt()).isEqualTo(now);

            server.recordHeartbeat(false, now);
            assertThat(server.onlineStatus()).isEqualTo(OnlineStatus.OFFLINE);
        }

        @Test
        @DisplayName("⚠️ 没有 setOnlineStatus —— 只有 invalidateOnlineStatus（打回 UNKNOWN）")
        void 只能打回未知() {
            Server server = server();
            server.recordHeartbeat(true, Instant.now());
            assertThat(server.onlineStatus()).isEqualTo(OnlineStatus.ONLINE);

            server.invalidateOnlineStatus();
            assertThat(server.onlineStatus())
                    .as("打回 UNKNOWN 而不是 OFFLINE ——「未知」与「否」是两个答案")
                    .isEqualTo(OnlineStatus.UNKNOWN);
        }
    }

    @Nested
    @DisplayName("Server：⚠️ 主机密钥（本模块最要紧的一组）")
    class HostKeyTest {

        @Test
        @DisplayName("首次观察到指纹 → 记录，返回 true（TOFU 的「首次接受」）")
        void 首次记录() {
            Server server = server();
            assertThat(server.hostKey()).isNull();

            boolean first = server.observeHostKey(hostKey((byte) 1));

            assertThat(first).isTrue();
            assertThat(server.hostKey().sha256()).isEqualTo(fingerprintOf((byte) 1));
        }

        @Test
        @DisplayName("指纹相同时 → 不改，返回 false")
        void 相同不改() {
            Server server = server();
            server.observeHostKey(hostKey((byte) 1));
            Instant before = server.updatedAt();

            boolean first = server.observeHostKey(hostKey((byte) 1));

            assertThat(first).isFalse();
            assertThat(server.updatedAt())
                    .as("相同指纹不应更新 updatedAt（它会让乐观锁无谓地前进）")
                    .isEqualTo(before);
        }

        @Test
        @DisplayName("⚠️⚠️ 指纹变更时**抛错且不改写**（本文件最要紧的一条）")
        void 指纹变更被拒且不改写() {
            Server server = server();
            server.observeHostKey(hostKey((byte) 1));
            String original = server.hostKey().sha256();

            assertThatThrownBy(() -> server.observeHostKey(hostKey((byte) 2)))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("主机密钥已变更");

            // ⚠️⚠️ 这一条断言区分「实现了 TOFU」与「实现了 no」：
            //    若 observeHostKey 自动覆盖，它就退化成「不校验」——
            //    MITM 只要在第二次连接时冒充即可。
            //    TOFU 的价值**全部**在「变更时拒绝」这一条上。
            assertThat(server.hostKey().sha256())
                    .as("指纹绝不被静默改写")
                    .isEqualTo(original);
        }

        @Test
        @DisplayName("显式确认：指纹正确 + 有原因 → 成功，且在线状态打回 UNKNOWN")
        void 显式确认成功() {
            Server server = server();
            server.observeHostKey(hostKey((byte) 1));
            server.recordHeartbeat(true, Instant.now());

            server.confirmHostKeyChange(hostKey((byte) 2), fingerprintOf((byte) 2), "机房迁移");

            assertThat(server.hostKey().sha256()).isEqualTo(fingerprintOf((byte) 2));
            assertThat(server.onlineStatus())
                    .as("换了指纹还没连过 → UNKNOWN")
                    .isEqualTo(OnlineStatus.UNKNOWN);
        }

        @Test
        @DisplayName("⚠️ 确认时指纹不匹配 → 被拒（防「无脑点确认」）")
        void 确认时指纹必须匹配() {
            Server server = server();
            server.observeHostKey(hostKey((byte) 1));

            assertThatThrownBy(() -> server.confirmHostKeyChange(
                    hostKey((byte) 2), fingerprintOf((byte) 9), "随便"))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("不一致");
        }

        @Test
        @DisplayName("⚠️ 确认时无指纹 / 无原因 → 被拒")
        void 确认需要指纹与原因() {
            Server server = server();
            server.observeHostKey(hostKey((byte) 1));

            assertThatThrownBy(() -> server.confirmHostKeyChange(hostKey((byte) 2), "", "原因"))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> server.confirmHostKeyChange(
                    hostKey((byte) 2), fingerprintOf((byte) 2), ""))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> server.confirmHostKeyChange(
                    hostKey((byte) 2), fingerprintOf((byte) 2), null))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 确认时接受带 SHA256: 前缀的粘贴值（用户从 ssh-keyscan 复制）")
        void 确认接受带前缀() {
            Server server = server();
            server.observeHostKey(hostKey((byte) 1));

            server.confirmHostKeyChange(hostKey((byte) 2), "SHA256:" + fingerprintOf((byte) 2), "换机器");

            assertThat(server.hostKey().sha256()).isEqualTo(fingerprintOf((byte) 2));
        }

        @Test
        @DisplayName("⚠️ 改地址 → 清空指纹信任（沿用旧指纹 = 跳过校验）")
        void 改地址清空信任() {
            Server server = server();
            server.observeHostKey(hostKey((byte) 1));
            server.recordHeartbeat(true, Instant.now());

            server.changeHost(new HostAddress("10.0.0.99"), new SshPort(2222));

            assertThat(server.hostKey())
                    .as("新地址必须重新走 TOFU —— 否则等于跳过主机密钥校验")
                    .isNull();
            assertThat(server.onlineStatus()).isEqualTo(OnlineStatus.UNKNOWN);
            assertThat(server.host().value()).isEqualTo("10.0.0.99");
            assertThat(server.port().value()).isEqualTo(2222);
        }

        @Test
        @DisplayName("⚠️ 改 SSH 用户**不清空**指纹（机器没变），但打回 UNKNOWN")
        void 改用户不清指纹() {
            Server server = server();
            server.observeHostKey(hostKey((byte) 1));
            server.recordHeartbeat(true, Instant.now());

            server.changeSshUser(new SshUser("root"));

            assertThat(server.hostKey()).as("机器没变，指纹仍有效").isNotNull();
            assertThat(server.onlineStatus()).as("换了用户还没连过").isEqualTo(OnlineStatus.UNKNOWN);
        }
    }

    @Nested
    @DisplayName("ServerCredential：状态机与退役前置条件")
    class CredentialTest {

        /** 造一个 SSH_KEY 凭据。 */
        private static ServerCredential credential() {
            return new ServerCredential(
                    1L,
                    new CredentialName("prod-deploy-key"),
                    CredentialType.SSH_KEY,
                    "v1:" + Base64.getEncoder().encodeToString(new byte[44]),
                    "v1",
                    fingerprintOf((byte) 1));
        }

        @Test
        @DisplayName("新建时是 ACTIVE，rotationNo = 0")
        void 新建() {
            ServerCredential credential = credential();

            assertThat(credential.status()).isEqualTo(CredentialStatus.ACTIVE);
            assertThat(credential.rotationNo()).isZero();
            assertThat(credential.isUsable()).isTrue();
        }

        @Test
        @DisplayName("轮换：rotationNo +1，内容与指纹都换")
        void 轮换() {
            ServerCredential credential = credential();

            credential.rotate(
                    "v2:" + Base64.getEncoder().encodeToString(new byte[44]),
                    "v2",
                    fingerprintOf((byte) 3));

            assertThat(credential.rotationNo()).isEqualTo(1);
            assertThat(credential.keyVersion()).isEqualTo("v2");
            assertThat(credential.fingerprint()).isEqualTo(fingerprintOf((byte) 3));
            assertThat(credential.isUsable()).as("轮换不改变状态").isTrue();
        }

        @Test
        @DisplayName("⚠️ 退役：无引用时成功，且**不可逆**")
        void 退役() {
            ServerCredential credential = credential();

            credential.retire(List.of());

            assertThat(credential.status()).isEqualTo(CredentialStatus.RETIRED);
            assertThat(credential.status().isTerminal()).isTrue();
            assertThat(credential.isUsable()).isFalse();
        }

        @Test
        @DisplayName("⚠️ 退役：**有引用时被拒，且错误信息列出服务器名**")
        void 有引用时不能退役() {
            ServerCredential credential = credential();

            assertThatThrownBy(() -> credential.retire(List.of("prod-web-01", "prod-web-02")))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("prod-web-01")
                    .as("列出名字而不是数量 —— 用户要知道先去哪几台改")
                    .hasMessageContaining("prod-web-02");

            assertThat(credential.status()).as("被拒后状态不变").isEqualTo(CredentialStatus.ACTIVE);
        }

        @Test
        @DisplayName("⚠️ 退役后不能再轮换 / 改名 / 退役（终态）")
        void 终态不可改() {
            ServerCredential credential = credential();
            credential.retire(List.of());

            assertThatThrownBy(() -> credential.rotate("v1:AAAA", "v1", fingerprintOf((byte) 1)))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> credential.rename(new CredentialName("new-name")))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> credential.retire(List.of()))
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ 用退役凭据连接 → requireUsable 抛错（提前拒绝，不等 SSH 认证失败）")
        void 退役后不可用() {
            ServerCredential credential = credential();
            credential.retire(List.of());

            assertThatThrownBy(credential::requireUsable)
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("已退役");
        }

        @Test
        @DisplayName("⚠️ 密文格式校验：明文（不以 v<数字>: 开头）被拒")
        void 拒绝明文() {
            assertThatThrownBy(() -> new ServerCredential(
                    1L, new CredentialName("bad"), CredentialType.SSH_KEY,
                    "-----BEGIN OPENSSH PRIVATE KEY-----", "v1", fingerprintOf((byte) 1)))
                    .as("应用层防线之一（库层有 ck_server_credential_secret_prefix）")
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("密文格式");
        }

        @Test
        @DisplayName("⚠️ 指纹与类型必须匹配（与库层 ck_..._fingerprint_by_type 同源）")
        void 指纹与类型匹配() {
            assertThatThrownBy(() -> new ServerCredential(
                    1L, new CredentialName("k"), CredentialType.SSH_KEY,
                    "v1:AAAA", "v1", null))
                    .as("SSH_KEY 必须有指纹")
                    .isInstanceOf(NexoraException.class);

            assertThatThrownBy(() -> new ServerCredential(
                    1L, new CredentialName("p"), CredentialType.PASSWORD,
                    "v1:AAAA", "v1", fingerprintOf((byte) 1)))
                    .as("PASSWORD 不应有指纹")
                    .isInstanceOf(NexoraException.class);
        }

        @Test
        @DisplayName("⚠️ toString 不含密文与指纹（它会进日志）")
        void toString不含敏感值() {
            ServerCredential credential = credential();

            assertThat(credential.toString())
                    .doesNotContain(credential.encryptedSecret())
                    .doesNotContain(fingerprintOf((byte) 1));
        }
    }

    @Nested
    @DisplayName("ServerGroup：删除前置条件")
    class GroupTest {

        @Test
        @DisplayName("组内有服务器 → 不能删，错误信息列出名字")
        void 组内非空不能删() {
            ServerGroup group =
                    new ServerGroup(1L, new ServerName("生产 Web"), "描述", 10);

            assertThatThrownBy(() -> group.requireRemovable(List.of("prod-web-01")))
                    .isInstanceOf(NexoraException.class)
                    .hasMessageContaining("prod-web-01");

            group.requireRemovable(List.of());
            group.requireRemovable(null);
        }
    }

    @Nested
    @DisplayName("ServerTag：颜色格式")
    class TagTest {

        @Test
        @DisplayName("合法颜色：#RGB 与 #RRGGBB")
        void 合法颜色() {
            assertThat(new ServerTag(1L, "生产", "#f00", 0).color()).isEqualTo("#f00");
            assertThat(new ServerTag(1L, "生产", "#ff0000", 0).color()).isEqualTo("#ff0000");
            assertThat(new ServerTag(1L, "生产", null, 0).color()).isNull();
            assertThat(new ServerTag(1L, "生产", "  ", 0).color()).isNull();
        }

        @Test
        @DisplayName("非法颜色被拒（与库层 ck_server_tag_color_format 同源）")
        void 非法颜色() {
            assertThatThrownBy(() -> new ServerTag(1L, "生产", "red", 0))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new ServerTag(1L, "生产", "#ff00", 0))
                    .isInstanceOf(NexoraException.class);
            assertThatThrownBy(() -> new ServerTag(1L, "生产", "ff0000", 0))
                    .isInstanceOf(NexoraException.class);
        }
    }
}
