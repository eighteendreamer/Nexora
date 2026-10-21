package com.nexora.ai.adapter.output.persistence;

import static com.nexora.ai.adapter.output.persistence.entity.table.AiProviderEntityTableDef.AI_PROVIDER_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.ai.adapter.output.persistence.entity.AiProviderEntity;
import com.nexora.ai.adapter.output.persistence.mapper.AiProviderMapper;
import com.nexora.ai.domain.AiErrorCode;
import com.nexora.ai.domain.model.AiProvider;
import com.nexora.ai.domain.model.AiProviderKind;
import com.nexora.ai.domain.model.BaseUrl;
import com.nexora.ai.domain.model.ModelName;
import com.nexora.ai.domain.model.ProviderCode;
import com.nexora.ai.domain.repository.AiProviderStore;
import com.nexora.core.common.exception.NexoraException;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/**
 * 模型配置仓储实现（{@code platform.ai_provider}）。
 *
 * <p>⚠️ {@code uk_ai_provider_code} 的冲突翻译成 409（{@code AI_PROVIDER_DUPLICATE}）——
 * 而不是让它冒成 500（`MEMORY.md` 2.24③ 同族：唯一冲突后当前事务已中止，别再查）。
 */
@Repository
public class AiProviderStoreImpl implements AiProviderStore {

    /** 平台租户（provider 是平台资产）。 */
    private static final long PLATFORM_TENANT = 0L;

    private final AiProviderMapper mapper;

    /**
     * 构造。
     *
     * @param mapper Mapper
     */
    public AiProviderStoreImpl(AiProviderMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public List<AiProvider> findAll() {
        QueryWrapper query = QueryWrapper.create()
                .from(AI_PROVIDER_ENTITY)
                .orderBy(AI_PROVIDER_ENTITY.CODE.asc());
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public Optional<AiProvider> findById(long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(AI_PROVIDER_ENTITY)
                .where(AI_PROVIDER_ENTITY.ID.eq(id));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public Optional<AiProvider> findByCode(String code) {
        QueryWrapper query = QueryWrapper.create()
                .from(AI_PROVIDER_ENTITY)
                .where(AI_PROVIDER_ENTITY.CODE.eq(code));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public Optional<AiProvider> findFirstEnabled() {
        QueryWrapper query = QueryWrapper.create()
                .from(AI_PROVIDER_ENTITY)
                .where(AI_PROVIDER_ENTITY.ENABLED.eq(true))
                .orderBy(AI_PROVIDER_ENTITY.CODE.asc())
                .limit(1);
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public AiProvider insert(AiProvider provider) {
        AiProviderEntity entity = toEntity(provider);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException duplicated) {
            throw new NexoraException(
                    AiErrorCode.AI_PROVIDER_DUPLICATE,
                    "已存在同 code 的模型配置：" + provider.code().value());
        }
        return toDomain(entity);
    }

    @Override
    public Optional<AiProvider> updateWithVersion(AiProvider provider) {
        if (provider.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带标识（id 不能为空）");
        }
        long expected = provider.version();
        AiProviderEntity entity = toEntity(provider);
        entity.setVersion(expected + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(AI_PROVIDER_ENTITY.ID.eq(provider.id()))
                .and(AI_PROVIDER_ENTITY.VERSION.eq(expected));
        if (mapper.updateByQuery(entity, false, wrapper) == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    private AiProviderEntity toEntity(AiProvider provider) {
        AiProviderEntity entity = new AiProviderEntity();
        entity.setId(provider.id());
        entity.setTenantId(PLATFORM_TENANT);
        entity.setCode(provider.code().value());
        entity.setKind(provider.kind().name());
        entity.setBaseUrl(provider.baseUrl().value());
        entity.setModel(provider.model().value());
        entity.setEncryptedApiKey(provider.encryptedApiKey());
        entity.setTimeoutSeconds(provider.timeoutSeconds());
        entity.setMaxOutputTokens(provider.maxOutputTokens());
        entity.setSupportsJsonSchema(provider.supportsJsonSchema());
        entity.setEnabled(provider.enabled());
        entity.setVersion(provider.version());
        entity.setCreatedAt(provider.createdAt());
        entity.setUpdatedAt(provider.updatedAt());
        return entity;
    }

    private AiProvider toDomain(AiProviderEntity entity) {
        return AiProvider.restore(
                entity.getId(),
                entity.getTenantId() == null ? PLATFORM_TENANT : entity.getTenantId(),
                ProviderCode.of(entity.getCode()),
                AiProviderKind.valueOf(entity.getKind()),
                BaseUrl.of(entity.getBaseUrl()),
                ModelName.of(entity.getModel()),
                entity.getEncryptedApiKey(),
                entity.getTimeoutSeconds() == null ? 30 : entity.getTimeoutSeconds(),
                entity.getMaxOutputTokens() == null ? 2048 : entity.getMaxOutputTokens(),
                Boolean.TRUE.equals(entity.getSupportsJsonSchema()),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
