package com.nexora.server.application;

import com.nexora.server.application.query.ServerCredentialView;
import com.nexora.server.domain.model.ServerCredential;
import com.nexora.server.domain.repository.ServerCredentialRepository;
import com.nexora.server.domain.repository.ServerRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 服务器凭据查询服务。
 *
 * <h2>⚠️⚠️ 本服务<u>不解密</u>、<u>不返回</u>任何密钥材料</h2>
 * <p>它返回的是 {@link ServerCredentialView} —— 那个 record
 * <strong>根本没有承载密钥的字段</strong>。
 * <p>因此「某条路径忘了脱敏」在<strong>类型层面不可能</strong>。
 *
 * <p>⚠️ 本类<strong>不注入 {@code ServerSecretPort}</strong> ——
 * 一个只读的服务没有理由能解密。
 * <p><strong>判据：能力不该被赋予给不需要它的地方。</strong>
 * 这与「用接口的形状强制约束」同源。
 */
@Service("serverCredentialQueryService")
public class ServerCredentialQueryService {

    private final ServerAccessGuard guard;
    private final ServerCredentialRepository credentialRepository;
    private final ServerRepository serverRepository;

    /**
     * 构造。
     *
     * @param guard                访问守卫
     * @param credentialRepository 凭据仓储
     * @param serverRepository     服务器仓储（数引用数用）
     */
    public ServerCredentialQueryService(
            ServerAccessGuard guard,
            ServerCredentialRepository credentialRepository,
            ServerRepository serverRepository) {
        this.guard = guard;
        this.credentialRepository = credentialRepository;
        this.serverRepository = serverRepository;
    }

    /**
     * 查全部凭据（**元数据，不含密钥**）。
     *
     * @return 凭据列表（按名称排序）
     */
    @Transactional(readOnly = true)
    public List<ServerCredentialView> list() {
        long tenantId = guard.tenantId();
        return credentialRepository.findAll(tenantId).stream()
                .map(credential -> toView(tenantId, credential))
                .toList();
    }

    /**
     * 装配一个凭据视图。
     *
     * @param tenantId   租户标识
     * @param credential 凭据
     * @return 视图
     */
    private ServerCredentialView toView(long tenantId, ServerCredential credential) {
        Long id = credential.id();
        long referencedBy = id == null ? 0L : serverRepository.countByCredentialId(tenantId, id);
        return new ServerCredentialView(
                id == null ? 0L : id,
                credential.name().value(),
                credential.type().name(),
                credential.fingerprint(),
                credential.rotationNo(),
                credential.status().name(),
                credential.keyVersion(),
                referencedBy,
                credential.version(),
                credential.updatedAt());
    }
}
