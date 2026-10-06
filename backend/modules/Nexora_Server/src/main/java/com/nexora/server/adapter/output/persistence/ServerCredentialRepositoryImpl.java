package com.nexora.server.adapter.output.persistence;

import static com.nexora.server.adapter.output.persistence.entity.table.ServerCredentialEntityTableDef.SERVER_CREDENTIAL_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.server.adapter.output.persistence.entity.ServerCredentialEntity;
import com.nexora.server.adapter.output.persistence.mapper.ServerCredentialMapper;
import com.nexora.server.domain.model.ServerCredential;
import com.nexora.server.domain.repository.ServerCredentialRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 服务器凭据仓储实现。
 *
 * <p>⚠️ <strong>本实现不持有明文</strong> —— 只读写 {@code encryptedSecret} 的密文。
 * 加解密由 {@code ServerSecretAdapter} 负责。
 *
 * <p>⚠️ <strong>{@code toDomain} 不得把 {@code encryptedSecret} 放进任何日志或异常消息</strong>
 * （§57：Secrets 不允许写普通日志）。
 */
@Repository
public class ServerCredentialRepositoryImpl implements ServerCredentialRepository {

    private final ServerCredentialMapper serverCredentialMapper;

    /**
     * 构造。
     *
     * @param serverCredentialMapper 凭据 Mapper
     */
    public ServerCredentialRepositoryImpl(ServerCredentialMapper serverCredentialMapper) {
        this.serverCredentialMapper = serverCredentialMapper;
    }

    @Override
    public Optional<ServerCredential> findById(long tenantId, long id) {
        ServerCredentialEntity entity = serverCredentialMapper.selectOneByQuery(QueryWrapper.create()
                .where(SERVER_CREDENTIAL_ENTITY.ID.eq(id))
                .and(SERVER_CREDENTIAL_ENTITY.TENANT_ID.eq(tenantId)));
        return Optional.ofNullable(entity).map(ServerCredentialRepositoryImpl::toDomain);
    }

    @Override
    public List<ServerCredential> findAll(long tenantId) {
        return serverCredentialMapper.selectListByQuery(QueryWrapper.create()
                        .where(SERVER_CREDENTIAL_ENTITY.TENANT_ID.eq(tenantId))
                        .orderBy(SERVER_CREDENTIAL_ENTITY.NAME.asc()))
                .stream()
                .map(ServerCredentialRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public ServerCredential insert(ServerCredential credential) {
        ServerCredentialEntity entity = toEntity(credential);
        serverCredentialMapper.insert(entity);
        // ⚠️ 回填主键
        return toDomain(entity);
    }

    @Override
    public Optional<ServerCredential> updateWithVersion(ServerCredential credential) {
        if (credential.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带凭据标识（id 不能为空）");
        }
        long expectedVersion = credential.version();
        ServerCredentialEntity entity = toEntity(credential);
        entity.setVersion(expectedVersion + 1);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(SERVER_CREDENTIAL_ENTITY.ID.eq(credential.id()))
                .and(SERVER_CREDENTIAL_ENTITY.TENANT_ID.eq(credential.tenantId()))
                .and(SERVER_CREDENTIAL_ENTITY.VERSION.eq(expectedVersion));
        int rows = serverCredentialMapper.updateByQuery(entity, false, wrapper);
        return rows == 0 ? Optional.empty() : Optional.of(toDomain(entity));
    }

    @Override
    public boolean existsByName(long tenantId, String name, Long excludeId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(SERVER_CREDENTIAL_ENTITY.TENANT_ID.eq(tenantId))
                .and(SERVER_CREDENTIAL_ENTITY.NAME.eq(name));
        if (excludeId != null) {
            wrapper.and(SERVER_CREDENTIAL_ENTITY.ID.ne(excludeId));
        }
        return serverCredentialMapper.selectCountByQuery(wrapper) > 0;
    }

    /**
     * 领域对象 → 实体。
     *
     * @param credential 凭据
     * @return 实体
     */
    private static ServerCredentialEntity toEntity(ServerCredential credential) {
        ServerCredentialEntity entity = new ServerCredentialEntity();
        entity.setId(credential.id());
        entity.setTenantId(credential.tenantId());
        entity.setName(credential.name().value());
        entity.setType(credential.type().name());
        entity.setEncryptedSecret(credential.encryptedSecret());
        entity.setKeyVersion(credential.keyVersion());
        entity.setFingerprint(credential.fingerprint());
        entity.setRotationNo(credential.rotationNo());
        entity.setStatus(credential.status().name());
        entity.setVersion(credential.version());
        entity.setCreatedAt(credential.createdAt());
        entity.setCreatedBy(credential.createdBy());
        entity.setUpdatedAt(credential.updatedAt());
        entity.setUpdatedBy(credential.updatedBy());
        return entity;
    }

    /**
     * 实体 → 领域对象。
     *
     * <p>⚠️ 走 {@code restore} 而不是构造器 —— 后者的
     * {@code normalizeFingerprint} 会<strong>按类型重校验指纹</strong>，
     * 而库里可能有历史数据（比如手工改过）不该在这里被拒。
     *
     * @param entity 实体
     * @return 凭据
     */
    private static ServerCredential toDomain(ServerCredentialEntity entity) {
        return ServerCredential.restore(
                entity.getId(), entity.getTenantId(), entity.getName(), entity.getType(),
                entity.getEncryptedSecret(), entity.getKeyVersion(), entity.getFingerprint(),
                entity.getRotationNo() == null ? 0 : entity.getRotationNo(),
                entity.getStatus(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(), entity.getUpdatedAt(),
                entity.getCreatedBy(), entity.getUpdatedBy());
    }
}
