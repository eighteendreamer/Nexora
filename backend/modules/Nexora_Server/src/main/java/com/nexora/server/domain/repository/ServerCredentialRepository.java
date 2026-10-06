package com.nexora.server.domain.repository;

import com.nexora.server.domain.model.ServerCredential;
import java.util.List;
import java.util.Optional;

/**
 * 服务器凭据仓储。
 *
 * <h2>⚠️ 本仓储<u>不做加解密</u></h2>
 * <p>它只读写 {@code encryptedSecret} 的<strong>密文</strong>。
 * 解密由 {@link ServerSecretPort} 负责（在 {@code infrastructure} 层实现）。
 *
 * <p><strong>为什么分开</strong>：若仓储顺手提供 {@code findPlaintext(...)}，
 * 那么「谁可以取明文」的答案就变成了「任何拿到仓储的人」——
 * 而那<strong>不可枚举</strong>。
 */
public interface ServerCredentialRepository {

    /**
     * 按标识查（带租户过滤）。
     *
     * @param tenantId 租户标识
     * @param id       凭据标识
     * @return 凭据，不存在时为空
     */
    Optional<ServerCredential> findById(long tenantId, long id);

    /**
     * 查全部（按名称排序）。
     *
     * @param tenantId 租户标识
     * @return 凭据列表
     */
    List<ServerCredential> findAll(long tenantId);

    /**
     * 新增。
     *
     * @param credential 凭据
     * @return 落库后的凭据（<strong>含生成的主键</strong>）
     */
    ServerCredential insert(ServerCredential credential);

    /**
     * 乐观锁更新（{@code version} 从聚合自身读取）。
     *
     * @param credential 凭据
     * @return 落库后的凭据；版本不匹配时为空
     */
    Optional<ServerCredential> updateWithVersion(ServerCredential credential);

    /**
     * 名称是否已存在。
     *
     * @param tenantId  租户标识
     * @param name      名称
     * @param excludeId 排除的标识
     * @return {@code true} 表示已存在
     */
    boolean existsByName(long tenantId, String name, Long excludeId);
}
