package com.nexora.server.adapter.output.transport.ssh;

import com.nexora.server.adapter.output.transport.ServerConnectionSpec;
import com.nexora.server.domain.model.HostKeyFingerprint;
import java.net.SocketAddress;
import java.security.PublicKey;
import org.apache.sshd.client.keyverifier.ServerKeyVerifier;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.config.keys.KeyUtils;

/**
 * Nexora 的主机密钥校验器（<strong>TOFU 语义的落点</strong>）。
 *
 * <h2>⚠️ 三种策略的区别<u>全部</u>在「变更时怎么办」</h2>
 * <table border="1">
 *   <caption>本校验器的行为</caption>
 *   <tr><th>策略</th><th>未知主机</th><th>指纹相同</th><th>指纹变更</th></tr>
 *   <tr><td>{@code STRICT}</td><td>❌ 拒</td><td>✅ 收</td><td>❌ <strong>拒</strong></td></tr>
 *   <tr><td>{@code ACCEPT_NEW}（默认）</td><td>✅ <strong>收（首次）</strong></td><td>✅ 收</td><td>❌ <strong>拒</strong></td></tr>
 *   <tr><td>{@code INSECURE}</td><td>✅ 收</td><td>✅ 收</td><td>⚠️ <strong>收</strong>（只用于本地测试）</td></tr>
 * </table>
 *
 * <h2>⚠️⚠️ {@code ACCEPT_NEW} 与 {@code INSECURE} 的唯一差别是「变更」那一列</h2>
 * <p>而<strong>正是那一列决定了安全性</strong>：
 * 若变更时自动接受，TOFU 就<strong>退化为「不校验」</strong> ——
 * MITM 只要在第二次连接时冒充即可。
 *
 * <p><strong>TOFU 的价值全部在「变更时拒绝」这一条上</strong>
 * （{@code 02-domain-model.md} §4.4）。
 *
 * <h2>⚠️ 本校验器只做「比对」，不做「改写」</h2>
 * <p>它<strong>不写</strong>任何存储。指纹的落库由 {@code Server.observeHostKey}
 * 在<strong>应用层</strong>做 —— 而它也会在变更时拒绝。
 * <p>因此「变更时拒绝」这条规则在<strong>两层都有</strong>：
 * 传输层（本类，拦住连接）与领域层（拦住落库）。
 * <strong>两层都必要</strong>：本类拦不住「有人直接改库」，领域层拦不住「连接已建立」。
 *
 * <p>⚠️ {@code expectedHostKey} 是<strong>已经记录的指纹</strong>（43 字符 Base64，无填充）；
 * 为 {@code null} 表示<strong>首次连接</strong>。
 */
public class NexoraServerKeyVerifier implements ServerKeyVerifier {

    private final ServerConnectionSpec.KnownHostsPolicy policy;
    private final String expectedHostKey;

    /**
     * 构造。
     *
     * @param policy          策略
     * @param expectedHostKey 已记录的指纹，可为 {@code null}（首次连接）
     */
    public NexoraServerKeyVerifier(
            ServerConnectionSpec.KnownHostsPolicy policy, String expectedHostKey) {
        this.policy = policy;
        this.expectedHostKey = expectedHostKey;
    }

    @Override
    public boolean verifyServerKey(
            ClientSession session, SocketAddress remoteAddress, PublicKey serverKey) {
        if (policy == ServerConnectionSpec.KnownHostsPolicy.INSECURE) {
            // ⚠️ 只用于本地测试 —— 生产环境用它等价于明文
            return true;
        }
        String actual = normalize(KeyUtils.getFingerPrint(serverKey));
        if (expectedHostKey == null || expectedHostKey.isBlank()) {
            // 首次连接：只有 ACCEPT_NEW 接受（STRICT 拒绝）
            return policy == ServerConnectionSpec.KnownHostsPolicy.ACCEPT_NEW;
        }
        // ⚠️⚠️ 指纹**必须**与记录的一致 —— 变更一律拒绝（无论策略）
        //    这一条是 TOFU 的全部价值所在
        return normalize(expectedHostKey).equals(actual);
    }

    /**
     * 归一化指纹。
     *
     * <p>⚠️ <strong>委托给 {@link HostKeyFingerprint#canonicalSha256(String)}</strong> ——
     * 本类原先自己写了一份（去前缀 + 去填充），而
     * {@code HostKeyFingerprint} 的构造器里也有一份。
     * 两处都对，但**任何一处改错都会让比较失效**，
     * 因此合并成一处（MEMORY §1.12：同一规则只能有一个实现）。
     *
     * @param fingerprint 指纹
     * @return 归一化后的纯 Base64
     */
    private static String normalize(String fingerprint) {
        return HostKeyFingerprint.canonicalSha256(fingerprint);
    }
}
