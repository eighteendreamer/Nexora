package com.nexora.server.application;

import com.nexora.server.adapter.output.transport.ServerConnectionSpec;
import com.nexora.server.domain.model.Server;
import org.springframework.stereotype.Component;

/**
 * 由服务器聚合装配 {@link ServerConnectionSpec}（<strong>唯一装配点</strong>）。
 *
 * <h2>⚠️ 为什么它是一个独立的类，而不是各服务里的私有方法</h2>
 * <p>有<strong>三处</strong>需要连接参数：连接测试、命令执行 / 终端 / 文件、心跳采集。
 * 三处各拼一遍，必然出现「有一处忘了带 {@code expectedHostKey}」这类分叉 ——
 * 而它的后果是<strong>那一条路径上的主机密钥校验被静默跳过</strong>。
 *
 * <p>判据：这不是「只做委托的便捷方法」（MEMORY §1.12），
 * 而是「同一份装配规则只有一处实现」——它的三个调用方拿到的是<strong>同一个形状</strong>。
 *
 * <h2>⚠️ 主机密钥策略恒为 {@code ACCEPT_NEW}</h2>
 * <p>本项目<strong>不用</strong> {@code STRICT}：{@code STRICT} 要求主机密钥
 * 事先已登记，而「登记」这个动作在我们的模型里就是「第一次连接成功」
 * （TOFU）。用 {@code STRICT} 会让<strong>首次连接永远失败</strong>。
 *
 * <p>⚠️ {@code ACCEPT_NEW} <strong>不是「不校验」</strong>：
 * 「变更时拒绝」由 {@code NexoraServerKeyVerifier}（传输层）与
 * {@code Server.observeHostKey}（领域层）<strong>两层</strong>保证。
 * 见 {@code ServerConnectionSpec.KnownHostsPolicy} 的类注释。
 *
 * <h2>⚠️ 本类<u>不</u>触碰凭据明文</h2>
 * <p>{@code spec} 里只有 {@code credentialId}；
 * 明文由 {@code SshTransport} 在建立连接的那一刻从 {@code ServerSecretPort} 取用。
 */
@Component("serverConnectionFactory")
public class ServerConnectionFactory {

    /**
     * 由服务器装配连接参数。
     *
     * @param server 服务器
     * @return 连接参数
     */
    public ServerConnectionSpec forServer(Server server) {
        return new ServerConnectionSpec(
                server.tenantId(),
                server.host(),
                server.port(),
                server.sshUser(),
                server.credentialId(),
                ServerConnectionSpec.DEFAULT_CONNECT_TIMEOUT,
                ServerConnectionSpec.KnownHostsPolicy.ACCEPT_NEW,
                // ⚠️ 尚未连接过时为 null → 传输层走「首次接受」（TOFU）
                server.hostKey() == null ? null : server.hostKey().sha256());
    }

    /**
     * 装配一份「<strong>只观察、不拒绝</strong>」的连接参数（供主机密钥确认使用）。
     *
     * <h2>⚠️ 为什么确认流程需要另一种装配</h2>
     * <p>{@code POST /servers/{id}/host-key/confirm} 要校验
     * 「用户粘贴的指纹」与「<strong>当前看到的</strong>指纹」一致
     * （{@code 04-api-contract.md} §五：防「无脑点确认」）。
     *
     * <p>但 {@link #forServer} 用的是<strong>已记录的</strong>指纹作期望值 ——
     * 指纹一旦变更，连接会被传输层<strong>直接拒绝</strong>，
     * 于是我们<strong>永远拿不到新指纹</strong>，用户也就无从确认。
     *
     * <p>因此这里刻意把 {@code expectedHostKey} 置为 {@code null}：
     * 传输层按「首次接受」处理，<strong>把真实指纹交出来</strong>，
     * 比对随后在 {@code Server.confirmHostKeyChange} 里发生。
     *
     * <p>⚠️ <strong>这不是安全降级</strong>：置 null 只是「不在此处拒绝」，
     * 拒绝的职责转移到<strong>比对</strong>那一步 ——
     * MITM 拿不出与用户粘贴值一致的密钥，因此仍然过不去。
     *
     * @param server 服务器
     * @return 连接参数（{@code expectedHostKey} 恒为 {@code null}）
     */
    public ServerConnectionSpec forObservation(Server server) {
        return new ServerConnectionSpec(
                server.tenantId(),
                server.host(),
                server.port(),
                server.sshUser(),
                server.credentialId(),
                ServerConnectionSpec.DEFAULT_CONNECT_TIMEOUT,
                ServerConnectionSpec.KnownHostsPolicy.ACCEPT_NEW,
                null);
    }
}
