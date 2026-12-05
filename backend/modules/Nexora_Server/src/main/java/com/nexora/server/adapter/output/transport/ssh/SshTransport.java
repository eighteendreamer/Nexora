package com.nexora.server.adapter.output.transport.ssh;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.failure.FailureHintMatcher;
import com.nexora.server.adapter.output.transport.CommandRequest;
import com.nexora.server.adapter.output.transport.CommandResult;
import com.nexora.server.adapter.output.transport.ConnectionProbeResult;
import com.nexora.server.adapter.output.transport.HostMetrics;
import com.nexora.server.adapter.output.transport.HostMetricsParser;
import com.nexora.server.adapter.output.transport.ServerConnectionSpec;
import com.nexora.server.adapter.output.transport.ServerTransport;
import com.nexora.server.adapter.output.transport.SftpSession;
import com.nexora.server.adapter.output.transport.ShellSession;
import com.nexora.server.domain.ServerErrorCode;
import com.nexora.server.domain.model.HostKeyFingerprint;
import com.nexora.server.domain.model.ServerCredential;
import com.nexora.server.domain.repository.ServerCredentialRepository;
import com.nexora.server.domain.repository.ServerSecretPort;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.PublicKey;
import java.time.Duration;
import java.util.Collection;
import java.util.EnumSet;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.channel.ClientChannel;
import org.apache.sshd.client.channel.ClientChannelEvent;
import org.apache.sshd.client.future.ConnectFuture;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.config.keys.FilePasswordProvider;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.config.keys.loader.KeyPairResourceLoader;
import org.apache.sshd.common.util.security.SecurityUtils;
import org.springframework.stereotype.Component;

/**
 * SSH 传输实现（<strong>Apache MINA SSHD</strong>）。
 *
 * <h2>⚠️ 为什么是 MINA SSHD 而不是 JSch</h2>
 * <ul>
 *   <li>原版 {@code com.jcraft:jsch} <strong>不支持 {@code rsa-sha2-*}</strong>，
 *       而 OpenSSH 8.8 起默认禁用 {@code ssh-rsa} ——
 *       用它会导致「用 RSA 密钥的服务器全部连不上」，
 *       且报错是「认证失败」，<strong>看起来像密码错了</strong>；</li>
 *   <li>MINA <strong>原生</strong>支持 ed25519 / curve25519 / chacha20
 *       （mwiede/jsch 的 fork 需要额外引入 BouncyCastle）；</li>
 *   <li>MINA 有 {@code sshd-putty} / {@code sshd-openpgp} ——
 *       而<strong>用户上传的私钥格式不可控</strong>。</li>
 * </ul>
 *
 * <h2>⚠️ 凭据在<u>建立连接的那一刻</u>取用并解密</h2>
 * <p>{@link ServerConnectionSpec} 只有 {@code credentialId}；
 * 明文由本类从 {@link ServerSecretPort} 取用，<strong>用完即弃</strong>。
 * <p>本类<strong>不缓存</strong>任何明文与 {@code KeyPair}。
 *
 * <h2>⚠️ 失败的分类</h2>
 * <p>本类把底层异常映射成 {@code FailureReason} ——
 * <strong>不把原始报错交出去</strong>（它可能含 IP、端口、认证细节）。
 */
@Component("sshTransport")
public class SshTransport implements ServerTransport {

    /**
     * 指标采集脚本（<strong>一条复合命令，不是 N 次往返</strong>）。
     *
     * <p>⚠️ 读 {@code /proc/*} 而不是 {@code top} / {@code free} ——
     * 后者的输出格式随发行版变化（见 {@link HostMetricsParser}）。
     * <p>⚠️ {@code df -kP} 与 {@code ss -H -ltn} 是例外，
     * 因此<strong>显式用了稳定选项</strong>。
     */
    private static final String METRICS_SCRIPT = String.join("\n",
            "echo '== os =='; cat /etc/os-release 2>/dev/null | head -5",
            "echo '== uptime =='; cat /proc/uptime",
            "echo '== loadavg =='; cat /proc/loadavg",
            "echo '== meminfo =='; grep -E '^(MemTotal|MemAvailable|SwapTotal|SwapFree)' /proc/meminfo",
            "echo '== cpu =='; grep '^cpu ' /proc/stat",
            "echo '== disk =='; df -kP 2>/dev/null | grep -vE '^(tmpfs|devtmpfs|overlay)'",
            "echo '== net =='; cat /proc/net/dev",
            "echo '== diskstats =='; grep -vE ' (ram|loop)' /proc/diskstats",
            // ⚠️ 两种工具都缺失时**不输出任何行** → 解析器得到 null（而不是 0）
            "echo '== tcp =='; if command -v ss >/dev/null 2>&1;"
                    + " then ss -H -tn 2>/dev/null | grep -c ESTAB;"
                    + " elif command -v netstat >/dev/null 2>&1;"
                    + " then netstat -tn 2>/dev/null | grep -c ESTABLISHED; fi",
            "echo '== hostname =='; hostname -f 2>/dev/null || hostname",
            "echo '== ip =='; ip -o -4 addr show 2>/dev/null | awk '{print $2, $4}'",
            // ⚠️ `-p` 是**必须**的：契约 `04` §2.9 承诺了 `processName`（示例 "sshd" / "nginx"），
            //    而 `ss -H -ltn`（不带 `-p`）**根本不输出进程名** ⇒ 该字段永远是 null。
            //    ⚠️ `-p` 只对**本进程有权限的 socket** 显示进程（非 root 时部分行没有
            //    `users:` 段）——这才有 `netstat -p` 兜底与「解析不到就留空」的两条降级。
            "echo '== ports =='; (ss -H -ltnp 2>/dev/null || ss -H -ltn 2>/dev/null"
                    + " || netstat -ltnp 2>/dev/null || netstat -ltn 2>/dev/null) | head -200");

    private final ServerSecretPort secretPort;
    private final ServerCredentialRepository credentialRepository;
    private final ServerOutboundPolicy outboundPolicy;

    private SshClient client;

    /**
     * 构造。
     *
     * @param secretPort           凭据加解密端口（**取明文的唯一入口**）
     * @param credentialRepository 凭据仓储（查类型）
     * @param outboundPolicy       出站地址守卫（SEC-01：防受限 SSRF 与 DNS 重绑定）
     */
    public SshTransport(
            ServerSecretPort secretPort,
            ServerCredentialRepository credentialRepository,
            ServerOutboundPolicy outboundPolicy) {
        this.secretPort = secretPort;
        this.credentialRepository = credentialRepository;
        this.outboundPolicy = outboundPolicy;
    }

    /**
     * 启动 SSH 客户端（<strong>应用启动时一次</strong>）。
     *
     * <p>⚠️ {@code SshClient} 是<strong>可复用的</strong> ——
     * 它内部管理连接池，不需要每次连接都新建。
     */
    @PostConstruct
    public void start() {
        client = SshClient.setUpDefaultClient();
        client.start();
    }

    /**
     * 停止 SSH 客户端。
     */
    @PreDestroy
    public void stop() {
        if (client != null) {
            client.stop();
        }
    }

    @Override
    public ConnectionProbeResult probe(ServerConnectionSpec spec) {
        long startNanos = System.nanoTime();
        try (ClientSession session = openSession(spec)) {
            // ⚠️⚠️ 取**服务端真实的公钥**，而不是回显 `spec.expectedHostKey()`。
            //
            //    回显是错的，而且错得**不报错**：首次连接时 expectedHostKey 为 null，
            //    于是 observeHostKey 收到 null → 抛 SERVER_HOST_KEY_UNKNOWN →
            //    **首次连接永远失败**，而报错信息看起来像「主机密钥策略太严」。
            //    TOFU 的「首次接受」必须建立在**观察到的**指纹上。
            PublicKey serverKey = session.getServerKey();
            if (serverKey == null) {
                // KEX 未完成时取不到 —— 按 OTHER 上报，而不是伪造一个指纹
                return ConnectionProbeResult.fail(
                        ConnectionProbeResult.FailureReason.OTHER, elapsed(startNanos));
            }
            String observed = HostKeyFingerprint.canonicalSha256(
                    KeyUtils.getFingerPrint(serverKey));
            String algorithm = KeyUtils.getKeyType(serverKey);
            // ⚠️ 只读探测：执行无害的 uptime，**不执行用户提供的任何内容**
            CommandResult result = runCommand(session, CommandRequest.of("uptime"));
            Duration elapsed = elapsed(startNanos);
            if (result.succeeded()) {
                return ConnectionProbeResult.ok(observed, algorithm, elapsed);
            }
            return ConnectionProbeResult.fail(
                    ConnectionProbeResult.FailureReason.OTHER, elapsed);
        } catch (IOException ex) {
            return ConnectionProbeResult.fail(classify(ex), elapsed(startNanos));
        }
    }

    @Override
    public CommandResult execute(ServerConnectionSpec spec, CommandRequest request) {
        try (ClientSession session = openSession(spec)) {
            return runCommand(session, request);
        } catch (IOException ex) {
            throw toNexoraException(ex);
        }
    }

    @Override
    public HostMetrics collectMetrics(ServerConnectionSpec spec) {
        try (ClientSession session = openSession(spec)) {
            CommandResult result = runCommand(
                    session, new CommandRequest(METRICS_SCRIPT, Duration.ofSeconds(30), 512 * 1024));
            return HostMetricsParser.parse(result.stdout());
        } catch (IOException ex) {
            throw toNexoraException(ex);
        }
    }

    @Override
    public ShellSession openShell(ServerConnectionSpec spec, ShellOptions options) {
        try {
            return SshShellSession.open(openSession(spec), options);
        } catch (IOException ex) {
            throw toNexoraException(ex);
        }
    }

    @Override
    public SftpSession openSftp(ServerConnectionSpec spec) {
        try {
            return SshSftpSession.open(openSession(spec));
        } catch (IOException ex) {
            throw toNexoraException(ex);
        }
    }

    // ────────────────────────────────────────────────────────────
    // 内部
    // ────────────────────────────────────────────────────────────

    /**
     * 建立并认证一个会话。
     *
     * @param spec 连接参数
     * @return 已认证的会话（**调用方负责关闭**）
     * @throws IOException 连接 / 认证失败
     */
    ClientSession openSession(ServerConnectionSpec spec) throws IOException {
        // ⚠️⚠️ **失败路径必须关闭已建立的会话**，否则会泄漏目标机的 sshd 连接槽位。
        //
        //    实测（2026-11-03，本地 sshd）：库里 106 台夹具服务器带凭据但口令是假的，
        //    心跳每 60 秒对它们各试一次 —— `sshd` 的 `MaxStartups` 计数
        //    **从 0 涨到 62（两轮）、再到 77**，而 `ss -tn | grep :2222` 与
        //    `ps aux | grep 'sshd: root'` 都是 **0**：计数器只增不减。
        //    计数到 100 后该主机**拒绝一切新连接**（`Connection closed`），
        //    连命令行 ssh 都连不上 —— 一台正常服务器被别人的失效凭据连累。
        //
        //    旧写法的问题：`client.connect(...).verify(...).getSession()` 是一个链式表达式，
        //    `verify` 抛异常时 `session` 变量**还没被赋值**，`try-with-resources`
        //    根本没进（调用方那层的 try 也没拿到 session）⇒ TCP 与 sshd 子进程都不关。
        // SEC-01：先经出站策略一次性解析并校验全部 IP，再用已校验的 IP 直连（阻断私网/元数据 SSRF 与 DNS 重绑定）
        String validatedHost = outboundPolicy.resolveAndValidate(spec.host());
        ConnectFuture future = client.connect(
                spec.sshUser().value(), validatedHost, spec.port().value());
        ClientSession session = null;
        boolean handedOver = false;
        try {
            session = future.verify(spec.connectTimeout()).getSession();
            session.setServerKeyVerifier(
                    new NexoraServerKeyVerifier(spec.knownHostsPolicy(), spec.expectedHostKey()));
            applyCredentials(session, spec);
            session.auth().verify(spec.connectTimeout());
            handedOver = true;
            return session;
        } finally {
            if (!handedOver && session != null) {
                // 强制关闭：认证失败/超时时连接已无用途，优雅关闭可能卡住
                session.close(true);
            }
        }
    }

    /**
     * 把凭据加到会话上（<strong>明文在此处出现并立即用完</strong>）。
     *
     * @param session 会话
     * @param spec    连接参数
     * @throws IOException 凭据不可用
     */
    private void applyCredentials(ClientSession session, ServerConnectionSpec spec)
            throws IOException {
        if (!spec.hasCredential()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_NOT_FOUND, "服务器尚未配置凭据，无法连接");
        }
        ServerCredential credential = credentialRepository
                .findById(tenantIdOf(spec), spec.credentialId())
                .orElseThrow(() -> new NexoraException(
                        ServerErrorCode.SERVER_CREDENTIAL_NOT_FOUND, "凭据不存在"));
        credential.requireUsable();
        // ⚠️ 明文只在下一行存在，用完立刻被 KeyPair / 密码身份持有（SSH 库内部）
        String plaintext = secretPort.decrypt(credential.encryptedSecret(), credential.keyVersion());
        if (credential.type().requiresFingerprint()) {
            for (KeyPair keyPair : loadKeyPairs(plaintext)) {
                session.addPublicKeyIdentity(keyPair);
            }
        } else {
            session.addPasswordIdentity(plaintext);
        }
    }

    /**
     * 从 PEM 字符串加载密钥对（<strong>支持 OpenSSH / PEM / PuTTY / OpenPGP</strong>）。
     *
     * @param privateKeyPem 私钥内容
     * @return 密钥对
     * @throws IOException 解析失败
     */
    private static Collection<KeyPair> loadKeyPairs(String privateKeyPem) throws IOException {
        try (InputStream in = new ByteArrayInputStream(
                privateKeyPem.getBytes(StandardCharsets.UTF_8))) {
            KeyPairResourceLoader loader = SecurityUtils.getKeyPairResourceParser();
            // ⚠️ 签名是 (SessionContext, NamedResource, FilePasswordProvider, InputStream)
            //    —— InputStream 在**最后**（我第一版放错了位置，编译器纠正了它）
            return loader.loadKeyPairs(null, null, FilePasswordProvider.EMPTY, in);
        } catch (GeneralSecurityException ex) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID, "私钥解析失败（格式不支持或已加密）");
        }
    }

    /**
     * 在一个已认证的会话上执行命令。
     *
     * @param session 会话
     * @param request 请求
     * @return 结果
     * @throws IOException 通道失败
     */
    // ⚠️ package-private 而非 private：超时判据（`waitFor` 事件集 vs `isClosed()`）是
    //    一个**只能靠桩复现**的竞态（真实 SSH 下时好时坏），必须能被同包测试直接驱动。
    static CommandResult runCommand(ClientSession session, CommandRequest request)
            throws IOException {
        BoundedOutputStream stdout = new BoundedOutputStream(request.maxOutputBytes());
        BoundedOutputStream stderr = new BoundedOutputStream(request.maxOutputBytes());
        long startNanos = System.nanoTime();
        try (ClientChannel channel = session.createExecChannel(request.command())) {
            channel.setOut(stdout);
            channel.setErr(stderr);
            channel.open().verify(request.timeout());
            // ⚠️ 用 timeout 而不是 0L（永久等待）—— 否则一条挂死的命令会占住线程
            //
            // ⚠️⚠️ 判据必须是 **waitFor 返回的事件集**，不能是 `channel.isClosed()`：
            //    `waitFor(CLOSED)` 返回含 CLOSED 就代表「远端已关闭 + EOF」，
            //    而 `isClosed()` 读的是**本地 closeFuture**，它**滞后于**该事件。
            //    实测（2026-11-03）：`events=[CLOSED, EOF, EXIT_STATUS, OPENED]` 同时
            //    `isClosed()==false` ⇒ 一条**已经成功执行完**的命令被判成超时，
            //    接口返 504，而 stdout 里明明有 69 字节输出。
            //    表现为**时好时坏**（竞态），是本类最难复现的一类缺陷。
            java.util.Set<ClientChannelEvent> events =
                    channel.waitFor(EnumSet.of(ClientChannelEvent.CLOSED), request.timeout());
            if (!events.contains(ClientChannelEvent.CLOSED)) {
                // 超时：主动关闭通道，让远端进程收到信号
                channel.close(true);
                throw new NexoraException(
                        ServerErrorCode.SERVER_COMMAND_TIMEOUT,
                        "命令执行超时（" + request.timeout().toSeconds() + "s）");
            }
            Integer exitStatus = channel.getExitStatus();
            return new CommandResult(
                    exitStatus == null ? -1 : exitStatus,
                    stdout.content(),
                    stderr.content(),
                    elapsed(startNanos),
                    (int) Math.min(Integer.MAX_VALUE, stdout.totalBytes() + stderr.totalBytes()),
                    stdout.truncated() || stderr.truncated());
        }
    }

    /**
     * 取租户标识。
     *
     * <p>⚠️ 从 {@code TenantContext} 取 —— 与 {@code ServerAccessGuard} 同源。
     * 本类不直接依赖守卫（它属于应用层），因此这里读 Core 的上下文。
     *
     * @param spec 连接参数
     * @return 租户标识
     */
    private static long tenantIdOf(ServerConnectionSpec spec) {
        // ⚠️⚠️ **不能**用 `TenantContext.requireId()`：心跳是后台线程，没有上下文，
        //    `requireId()` 会抛异常 ⇒ 每一次心跳采集都失败（服务器永远 OFFLINE）。
        //    租户由 spec 显式携带（来自服务器行本身）。
        return spec.tenantId();
    }

    /**
     * 把底层异常分类（**不给原始报错**）。
     *
     * @param ex 异常
     * @return 分类
     */
    /**
     * 按消息措辞归类的规则表（{@code TD-6}：机制在 Core，词汇表在本模块）。
     *
     * <p>⚠️ <b>顺序即优先级</b>：提示词天然重叠（{@code "timeout"} ⊂ {@code "connection timed out"}），
     * 谁先判谁赢。改成散落的 {@code if} 后，加一条规则时很容易插错位置而<b>不报错</b>。
     */
    private static final java.util.List<FailureHintMatcher.Rule<ConnectionProbeResult.FailureReason>>
            HINT_RULES = java.util.List.of(
                    new FailureHintMatcher.Rule<>(
                            java.util.List.of("connection refused"),
                            ConnectionProbeResult.FailureReason.CONNECTION_REFUSED),
                    new FailureHintMatcher.Rule<>(
                            java.util.List.of("timed out", "timeout"),
                            ConnectionProbeResult.FailureReason.TIMEOUT),
                    new FailureHintMatcher.Rule<>(
                            java.util.List.of("unknown host", "name or service"),
                            ConnectionProbeResult.FailureReason.DNS_FAILURE),
                    new FailureHintMatcher.Rule<>(
                            java.util.List.of("auth", "denied"),
                            ConnectionProbeResult.FailureReason.AUTH_FAILED),
                    new FailureHintMatcher.Rule<>(
                            java.util.List.of("key", "host"),
                            ConnectionProbeResult.FailureReason.HOST_KEY_REJECTED));

    private static ConnectionProbeResult.FailureReason classify(IOException ex) {
        return FailureHintMatcher.firstMatch(ex, HINT_RULES)
                .orElse(ConnectionProbeResult.FailureReason.OTHER);
    }

    /**
     * 把 IO 异常转成模块错误码。
     *
     * <p>⚠️ <strong>主机密钥被拒要映射成 {@code SERVER_HOST_KEY_CHANGED}，
     * 不能笼统地报「不可达」</strong>：
     * 两者对用户是<strong>完全不同</strong>的两件事 ——
     * 「服务器挂了」要去看机器，「对方换了密钥」是<strong>安全事件</strong>。
     * 心跳任务据此决定是否记一条 WARN 级的告警日志。
     *
     * <p>（原先三种原因都落到 {@code SERVER_UNREACHABLE}，
     * 于是「主机密钥变更」在心跳日志里看起来就是「连不上」——
     * 而那正是最需要被看见的一件事。）
     *
     * @param ex 异常
     * @return 异常
     */
    private static NexoraException toNexoraException(IOException ex) {
        ConnectionProbeResult.FailureReason reason = classify(ex);
        return switch (reason) {
            case AUTH_FAILED -> new NexoraException(
                    ServerErrorCode.SERVER_AUTH_FAILED,
                    "SSH 认证失败（" + reason.name() + "）", ex);
            case HOST_KEY_REJECTED -> new NexoraException(
                    ServerErrorCode.SERVER_HOST_KEY_CHANGED,
                    "服务器主机密钥已变更，连接被拒绝（" + reason.name() + "）", ex);
            default -> new NexoraException(
                    ServerErrorCode.SERVER_UNREACHABLE,
                    "服务器不可达（" + reason.name() + "）", ex);
        };
    }

    /**
     * 计算耗时。
     *
     * @param startNanos 起始纳秒
     * @return 耗时
     */
    private static Duration elapsed(long startNanos) {
        return Duration.ofNanos(System.nanoTime() - startNanos);
    }

}
