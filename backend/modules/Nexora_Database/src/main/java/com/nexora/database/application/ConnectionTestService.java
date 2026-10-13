package com.nexora.database.application;

import com.nexora.core.security.secret.SecretCipher;
import com.nexora.database.domain.model.ConnectionProbeResult;
import com.nexora.database.domain.model.DatabaseAccessSpec;
import com.nexora.database.domain.model.DatabaseConnection;
import com.nexora.database.domain.model.DatabaseCredential;
import com.nexora.database.domain.port.DatabaseAccessPort;
import com.nexora.database.domain.repository.DatabaseCredentialRepository;
import org.springframework.stereotype.Component;

/**
 * 测试连接（{@code 04} 端点 5 —— ⭐ **恒 200 的结论信封**）。
 *
 * <h2>⚠️ 失败不是错误码（照 M13 {@code collect} 的判据）</h2>
 * <p>「连不上」正是本动作<strong>要测的东西</strong> —— 失败被收敛成
 * {@link ConnectionProbeResult}（结论 + 可读说明），端点恒 200。
 *
 * <h2>⚠️ 三个「不」（{@code 04} §3.5）</h2>
 * <ul>
 *   <li><b>不执行用户 SQL</b>（只探测：连接 + 取版本 + 是否只读账号）；</li>
 *   <li><b>不进历史</b>（它是诊断，不是查询）；</li>
 *   <li><b>不进审计的 highRisk 轨</b>（只读诊断）。</li>
 * </ul>
 *
 * <h2>⚠️ DISABLED 连接也允许测（{@code 02} §3.4 的刻意例外）</h2>
 * <p>「停用」是停「用它执行查询」，不是停「诊断它」——排查一条连不上的连接，
 * 第一步就是先测。因此这里<strong>不检查状态</strong>（其余路径都 409）。
 */
@Component("databaseConnectionTestService")
public class ConnectionTestService {

    private final DatabaseCredentialRepository credentialRepository;

    private final DatabaseAccessPort accessPort;

    private final SecretCipher secretCipher;

    private final ConnectionQueryService queryService;

    /**
     * 构造。
     *
     * @param credentialRepository 凭据仓储（解密前的密文来源）
     * @param accessPort           数据库访问端口（探测变体）
     * @param secretCipher         平台唯一加解密 bean
     * @param queryService         查询服务（404 语义的唯一实现）
     */
    public ConnectionTestService(
            DatabaseCredentialRepository credentialRepository,
            DatabaseAccessPort accessPort,
            SecretCipher secretCipher,
            ConnectionQueryService queryService) {
        this.credentialRepository = credentialRepository;
        this.accessPort = accessPort;
        this.secretCipher = secretCipher;
        this.queryService = queryService;
    }

    /**
     * 测试连接（**恒结论信封**）。
     *
     * @param tenantId 租户
     * @param id       连接标识
     * @return 探测结论
     */
    public ConnectionProbeResult test(long tenantId, long id) {
        DatabaseConnection connection = queryService.require(tenantId, id);
        DatabaseCredential credential = credentialRepository
                .findByConnectionId(tenantId, id)
                .orElseThrow(() -> new IllegalStateException(
                        "连接 " + id + " 缺少凭据行（1:1 引用被破坏）"));
        // ⚠️ 明文生命周期：解密 → 构造 spec → 立即交给端口 → 随栈帧/GC 消失（01 D107）
        DatabaseAccessSpec spec = new DatabaseAccessSpec(
                connection.kind(),
                connection.host(),
                connection.port(),
                connection.databaseName(),
                connection.params(),
                credential.username().value(),
                secretCipher.decrypt(credential.encryptedSecret()));
        return accessPort.probe(spec);
    }
}
