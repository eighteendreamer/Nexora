package com.nexora.database.domain.repository;

import com.nexora.database.domain.model.DatabaseCredential;
import java.util.Optional;

/**
 * 数据库凭据仓储（1:1 连接；随连接连带软删）。
 *
 * <p>⚠️ {@link #findByConnectionId} 是**执行查询的热路径**（每次执行都要解密连接凭据）——
 * 库层 {@code uk_database_credential_connection} 就是为它准备的（唯一索引即点查）。
 */
public interface DatabaseCredentialRepository {

    /**
     * 插入（回填主键）。
     *
     * @param credential 凭据（未持久化）
     * @return 带标识的凭据
     */
    DatabaseCredential insert(DatabaseCredential credential);

    /**
     * 按标识查（未软删）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 凭据
     */
    Optional<DatabaseCredential> findById(long tenantId, long id);

    /**
     * 按连接查（未软删；1:1 —— 至多一条）。
     *
     * @param tenantId     租户
     * @param connectionId 连接标识
     * @return 凭据
     */
    Optional<DatabaseCredential> findByConnectionId(long tenantId, long connectionId);

    /**
     * 乐观锁更新（替换凭据 / 连带软删都走它——版本递增只在实现一处）。
     *
     * @param credential 凭据（{@code id} 与 {@code version} 必填）
     * @return 更新后的凭据；冲突为空
     */
    Optional<DatabaseCredential> updateWithVersion(DatabaseCredential credential);
}
