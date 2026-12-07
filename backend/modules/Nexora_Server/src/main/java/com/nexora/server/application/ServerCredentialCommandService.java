package com.nexora.server.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.server.application.command.CreateServerCredentialCommand;
import com.nexora.server.application.command.RetireServerCredentialCommand;
import com.nexora.server.application.command.RotateServerCredentialCommand;
import com.nexora.server.domain.ServerErrorCode;
import com.nexora.server.domain.model.CredentialName;
import com.nexora.server.domain.model.CredentialType;
import com.nexora.server.domain.model.Server;
import com.nexora.server.domain.model.ServerCredential;
import com.nexora.server.domain.repository.ServerCredentialRepository;
import com.nexora.server.domain.repository.ServerRepository;
import com.nexora.server.domain.repository.ServerSecretPort;
import com.nexora.server.domain.service.ServerCredentialPolicy;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 服务器凭据命令服务。
 *
 * <h2>⚠️ 明文的三条纪律（本类是它们的主要落点）</h2>
 * <ol>
 *   <li><strong>校验 → 加密 → 丢弃</strong>：明文在方法返回后<strong>不再被任何对象持有</strong>；</li>
 *   <li><strong>不写日志</strong>：本类的任何日志与异常消息都不含明文与密文；</li>
 *   <li><strong>不进审计</strong>：审计只记标识、类型、轮换次数。</li>
 * </ol>
 *
 * <h2>⚠️ 轮换 / 退役后必须把引用它的服务器打回 {@code UNKNOWN}</h2>
 * <p>因为「换了凭据之后还没连过」——
 * {@code OFFLINE} 是<strong>观测结论</strong>（「我连了，连不上」），
 * 而此刻我们<strong>还没连过</strong>，正确的状态是<strong>未知</strong>。
 * <p>显示 {@code OFFLINE} 会让用户以为「服务器挂了」。
 *
 * <p>⚠️ <strong>连接池的逐出不在本类</strong>：池属于传输层
 * （{@code adapter/output/transport}），而它<strong>尚未交付</strong>。
 * 已登记为待办：池落地时本类需要调用它的逐出方法，否则
 * 「改了密码之后一直认证失败，直到 5 分钟后空闲回收」——
 * 而<strong>用户会以为新密码错了</strong>。
 */
@Service("serverCredentialCommandService")
public class ServerCredentialCommandService {

    private final ServerAccessGuard guard;
    private final ServerCredentialRepository credentialRepository;
    private final ServerRepository serverRepository;
    private final ServerSecretPort secretPort;
    private final ServerWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param guard                访问守卫
     * @param credentialRepository 凭据仓储
     * @param serverRepository     服务器仓储（查引用用）
     * @param secretPort           凭据加解密端口
     * @param writeSupport         写支撑
     */
    public ServerCredentialCommandService(
            ServerAccessGuard guard,
            ServerCredentialRepository credentialRepository,
            ServerRepository serverRepository,
            ServerSecretPort secretPort,
            ServerWriteSupport writeSupport) {
        this.guard = guard;
        this.credentialRepository = credentialRepository;
        this.serverRepository = serverRepository;
        this.secretPort = secretPort;
        this.writeSupport = writeSupport;
    }

    /**
     * 新建凭据。
     *
     * <p><strong>顺序不可调换</strong>：
     * ① 校验明文格式 → ② 算指纹 → ③ 查重名 → ④ 加密 → ⑤ 落库 → ⑥ 审计。
     * <p>若先加密再校验，一个格式错误的私钥会被<strong>加密存进去</strong>，
     * 而失败要到<strong>第一次连接</strong>才暴露（报错是「认证失败」，
     * 看起来像密码错了）—— <strong>加密是不可逆的</strong>。
     *
     * @param command 命令
     * @return 落库后的凭据
     * @throws NexoraException 名称重复 / 明文格式非法 / 公钥缺失
     */
    @Transactional
    public ServerCredential create(CreateServerCredentialCommand command) {
        long tenantId = TenantContext.requireBusinessId(guard.tenantId());

        // ① 明文格式校验（**必须在加密之前** —— 加密不可逆）
        secretPort.requireValidPlaintext(command.type(), command.plaintext());
        // ② 指纹（SSH_KEY 从公钥算；PASSWORD 为 null）
        String fingerprint = fingerprintFor(command.type(), command.publicKey());
        // ③ 重名（库层 uk_server_credential_name 是最终防线，这里给可读错误）
        if (credentialRepository.existsByName(tenantId, command.name(), null)) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_NAME_DUPLICATED,
                    "同租户下已存在同名凭据：" + command.name());
        }
        // ④ 加密（返回值同时含密文与主密钥版本 —— 它们只有一个来源）
        ServerSecretPort.EncryptedSecret encrypted = secretPort.encrypt(command.plaintext());

        ServerCredential credential = new ServerCredential(
                tenantId,
                new CredentialName(command.name()),
                command.type(),
                encrypted.ciphertext(),
                encrypted.keyVersion(),
                fingerprint);
        // ⑤ 落库
        ServerCredential saved = credentialRepository.insert(credential);
        // ⑥ 审计（**不含凭据内容**）
        writeSupport.audit(
                requireId(saved), "server.credential.create", true, "type=" + saved.type().name());
        return saved;
    }

    /**
     * 轮换凭据。
     *
     * @param command 命令
     * @return 落库后的凭据（{@code rotationNo} 已 +1）
     * @throws NexoraException 不存在 / 已退役 / 版本冲突 / 明文格式非法
     */
    @Transactional
    public ServerCredential rotate(RotateServerCredentialCommand command) {
        long tenantId = guard.tenantId();
        ServerCredential credential = guard.requireCredential(command.credentialId());
        writeSupport.requireVersion(
                command.version(), credential.version(), credential.status().name());

        secretPort.requireValidPlaintext(credential.type(), command.plaintext());
        String fingerprint = fingerprintFor(credential.type(), command.publicKey());
        ServerSecretPort.EncryptedSecret encrypted = secretPort.encrypt(command.plaintext());

        // 领域方法内会拒绝「已退役」
        credential.rotate(encrypted.ciphertext(), encrypted.keyVersion(), fingerprint);
        ServerCredential saved = credentialRepository
                .updateWithVersion(credential)
                .orElseThrow(writeSupport::concurrent);

        // ⚠️ 把引用它的服务器打回 UNKNOWN（还没用新凭据连过）
        invalidateReferencingServers(tenantId, command.credentialId());

        writeSupport.audit(
                requireId(saved), "server.credential.rotate", true,
                "rotationNo=" + saved.rotationNo() + ", keyVersion=" + saved.keyVersion());
        return saved;
    }

    /**
     * 退役凭据（<strong>高危 + 不可逆 + 二次确认</strong>）。
     *
     * @param command 命令
     * @return 落库后的凭据（状态为 {@code RETIRED}）
     * @throws NexoraException 未确认 / 不存在 / 已退役 / 仍有引用 / 版本冲突
     */
    @Transactional
    public ServerCredential retire(RetireServerCredentialCommand command) {
        // ⚠️ 前端确认框**不是安全边界** —— 服务端必须自己判
        CommandSupport.requireConfirmed(command.confirmed(), "退役凭据");

        long tenantId = guard.tenantId();
        ServerCredential credential = guard.requireCredential(command.credentialId());
        writeSupport.requireVersion(
                command.version(), credential.version(), credential.status().name());

        // ⚠️ 前置检查：查引用（**返回名字** —— 错误信息要列出它们，不是给数量）
        List<String> referencing =
                serverRepository.findNamesByCredentialId(tenantId, command.credentialId());
        // 规则在聚合里强制（数据从外面给）—— 有引用时它会抛错并列出名字
        credential.retire(referencing);
        ServerCredential saved = credentialRepository
                .updateWithVersion(credential)
                .orElseThrow(writeSupport::concurrent);

        writeSupport.audit(
                requireId(saved), "server.credential.retire", true,
                "status=" + saved.status().name());
        return saved;
    }

    /**
     * 把引用某凭据的服务器打回 {@code UNKNOWN}。
     *
     * <p>⚠️ 走 {@code findByCredentialId}（**返回聚合**）而不是
     * 「查名字再反查 id」—— 后者是一次多余的往返，且依赖名字定位是脆弱的。
     *
     * @param tenantId     租户标识
     * @param credentialId 凭据标识
     */
    private void invalidateReferencingServers(long tenantId, long credentialId) {
        for (Server server : serverRepository.findByCredentialId(tenantId, credentialId)) {
            server.invalidateOnlineStatus();
            serverRepository.updateWithVersion(server);
        }
    }

    /**
     * 按类型算指纹。
     *
     * @param type      类型
     * @param publicKey 公钥行
     * @return 指纹；{@code PASSWORD} 时为 {@code null}
     * @throws NexoraException {@code SSH_KEY} 缺公钥
     */
    private static String fingerprintFor(CredentialType type, String publicKey) {
        if (!type.requiresFingerprint()) {
            return null;
        }
        if (publicKey == null || publicKey.isBlank()) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID,
                    "SSH 密钥必须同时提供公钥（OpenSSH 的指纹定义就是公钥 blob 的 SHA-256）");
        }
        return ServerCredentialPolicy.fingerprintOf(publicKey);
    }

    /**
     * 取聚合的标识（**落库后必非空**，为空说明 {@code insert} 没回填主键）。
     *
     * @param credential 凭据
     * @return 标识
     * @throws NexoraException 标识为空（说明仓储的 insert 没回填主键）
     */
    private static long requireId(ServerCredential credential) {
        if (credential.id() == null) {
            throw new NexoraException(
                    ServerErrorCode.SERVER_CREDENTIAL_INVALID,
                    "凭据落库后没有标识 —— 仓储的 insert 必须回填主键");
        }
        return credential.id();
    }
}
