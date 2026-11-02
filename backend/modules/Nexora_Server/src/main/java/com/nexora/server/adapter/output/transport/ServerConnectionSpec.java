package com.nexora.server.adapter.output.transport;

import com.nexora.server.domain.model.HostAddress;
import com.nexora.server.domain.model.SshPort;
import com.nexora.server.domain.model.SshUser;
import java.time.Duration;

/**
 * 连接一台服务器所需的<strong>全部参数</strong>。
 *
 * <h2>⚠️⚠️ 本类型<u>不含</u>任何明文凭据</h2>
 * <p>它只有一个 {@code credentialId}（外键）。
 * 明文由 {@code ServerSecretPort} 在<strong>建立连接的那一刻</strong>取用并解密。
 *
 * <p><strong>为什么这样设计</strong>（{@code 01-module-design.md} D3）：
 * 让 {@code ServerTransport} 的<strong>任何方法签名里都不出现明文密码/私钥</strong> ——
 * 于是「不小心把凭据传进日志」在<strong>类型层面就不可能</strong>。
 *
 * <p>与 {@code 00-scope.md} §2.2 的「<em>不存在 &gt; 置空</em>」同源：
 * 一个不存在的字段，永远不会被某条路径漏掉脱敏。
 *
 * <h2>⚠️ 主机密钥策略也在本对象里</h2>
 * <p>{@link KnownHostsPolicy} 决定「首次连接是否接受未知主机」。
 * 默认 {@code ACCEPT_NEW}（TOFU）——
 * 但<strong>指纹变更时一律拒绝</strong>，无论策略是什么
 * （{@code 02-domain-model.md} §4.4：自动接受变更与不校验等价）。
 *
 * @param tenantId     所属租户（**必须由调用方显式给出**，见下方 {@code ⚠️⚠️}）
 * @param host         地址
 * @param port         SSH 端口
 * @param sshUser      SSH 用户名
 * @param credentialId 凭据标识（**只是标识**），可为 {@code null}（未配凭据）
 * @param connectTimeout 连接超时
 * @param knownHostsPolicy 主机密钥策略
 * @param expectedHostKey 已记录的主机密钥指纹，可为 {@code null}（首次连接）
 */
// ⚠️⚠️ `tenantId` 是**显式字段**，不能靠 `TenantContext` 取。
//
//   实测（2026-11-03）：凭据查询需要租户，而旧实现用 `TenantContext.requireId()`。
//   请求线程（连接测试 / 执行命令）有上下文，所以**单点测试全绿**；
//   但**心跳是后台线程**，没有上下文 ⇒ `requireId()` 抛异常 ⇒
//   **每一次心跳采集都失败**，所有服务器永远 OFFLINE、指标表永远空。
//   而这条路径的表现是「心跳跑了、状态还是离线」，只记 DEBUG，几乎无法察觉。
//   服务器行本身带着 `tenantId`（`findHeartbeatBatch` 是跨租户取的），
//   所以正确的做法是把它**随 spec 一起传下来**。
public record ServerConnectionSpec(
        long tenantId,
        HostAddress host,
        SshPort port,
        SshUser sshUser,
        Long credentialId,
        Duration connectTimeout,
        KnownHostsPolicy knownHostsPolicy,
        String expectedHostKey) {

    /** 默认连接超时。 */
    public static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(10);

    /**
     * 紧凑构造器：补默认值。
     *
     * @param host            地址
     * @param port            端口
     * @param sshUser         用户
     * @param credentialId    凭据标识
     * @param connectTimeout  连接超时
     * @param knownHostsPolicy 主机密钥策略
     * @param expectedHostKey 期望的指纹
     */
    public ServerConnectionSpec {
        if (connectTimeout == null || connectTimeout.isZero() || connectTimeout.isNegative()) {
            connectTimeout = DEFAULT_CONNECT_TIMEOUT;
        }
        if (knownHostsPolicy == null) {
            knownHostsPolicy = KnownHostsPolicy.ACCEPT_NEW;
        }
    }

    /**
     * 是否已配置凭据。
     *
     * @return {@code true} 表示可以尝试连接
     */
    public boolean hasCredential() {
        return credentialId != null;
    }

    /**
     * 主机密钥策略。
     *
     * <h2>⚠️ {@code ACCEPT_NEW} 的语义是「首次接受、<u>变更拒绝</u>」</h2>
     * <p>它<strong>不是</strong>「从不校验」（那是 {@code INSECURE}）。
     * 两者的差别<strong>全部</strong>在「变更时怎么办」上 ——
     * 而这一条由<strong>调用方</strong>（{@code Server.observeHostKey}）保证：
     * 它在本类型之外持有「已记录的指纹」并拒绝变更。
     *
     * <p>⚠️ {@code INSECURE} <strong>只用于本地测试</strong> ——
     * 搜索结果原文：「绝对禁止在生产环境或公共网络中使用，会直接暴露在中间人攻击」。
     */
    public enum KnownHostsPolicy {

        /** 只接受<strong>已记录</strong>的指纹；未知主机直接拒绝。 */
        STRICT,

        /**
         * 首次接受并记录；<strong>已变更则拒绝</strong>（TOFU，默认）。
         *
         * <p>由 {@code Server.observeHostKey} 在连接后比对 ——
         * 本层只负责<strong>把观察到的指纹交出去</strong>。
         */
        ACCEPT_NEW,

        /**
         * 从不校验（<strong>只用于本地测试</strong>）。
         *
         * <p>⚠️ 生产环境使用它<strong>等价于明文</strong>。
         */
        INSECURE
    }
}
