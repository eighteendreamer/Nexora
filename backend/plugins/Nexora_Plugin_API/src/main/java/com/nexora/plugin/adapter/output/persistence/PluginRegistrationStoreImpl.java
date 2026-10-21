package com.nexora.plugin.adapter.output.persistence;

import static com.nexora.plugin.adapter.output.persistence.entity.table.PluginRegistrationEntityTableDef.PLUGIN_REGISTRATION_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.plugin.adapter.output.persistence.entity.PluginRegistrationEntity;
import com.nexora.plugin.adapter.output.persistence.mapper.PluginRegistrationMapper;
import com.nexora.plugin.domain.PluginErrorCode;
import com.nexora.plugin.domain.model.PluginRegistration;
import com.nexora.plugin.domain.repository.PluginRegistrationStore;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/** 插件登记仓储实现（{@code platform.plugin_registration}）。 */
@Repository
public class PluginRegistrationStoreImpl implements PluginRegistrationStore {

    /** 平台租户（登记是平台资产）。 */
    private static final long PLATFORM_TENANT = 0L;

    private final PluginRegistrationMapper mapper;

    private final PluginJson json;

    /**
     * 构造。
     *
     * @param mapper Mapper
     * @param json   jsonb 转换
     */
    public PluginRegistrationStoreImpl(PluginRegistrationMapper mapper, PluginJson json) {
        this.mapper = mapper;
        this.json = json;
    }

    @Override
    public List<PluginRegistration> findPage(
            String extensionPoint, Boolean enabled, int offset, int limit) {
        QueryWrapper query = baseQuery(extensionPoint, enabled)
                .orderBy(PLUGIN_REGISTRATION_ENTITY.CREATED_AT.desc(),
                        PLUGIN_REGISTRATION_ENTITY.ID.desc())
                .limit(Math.max(1, limit))
                .offset(Math.max(0, offset));
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public long count(String extensionPoint, Boolean enabled) {
        return mapper.selectCountByQuery(baseQuery(extensionPoint, enabled));
    }

    @Override
    public List<PluginRegistration> findAll() {
        QueryWrapper query = QueryWrapper.create()
                .from(PLUGIN_REGISTRATION_ENTITY)
                .orderBy(PLUGIN_REGISTRATION_ENTITY.ID.asc());
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public Optional<PluginRegistration> findById(long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(PLUGIN_REGISTRATION_ENTITY)
                .where(PLUGIN_REGISTRATION_ENTITY.ID.eq(id));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public Optional<PluginRegistration> findByPluginId(String pluginId) {
        QueryWrapper query = QueryWrapper.create()
                .from(PLUGIN_REGISTRATION_ENTITY)
                .where(PLUGIN_REGISTRATION_ENTITY.PLUGIN_ID.eq(pluginId));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public PluginRegistration insert(PluginRegistration registration) {
        PluginRegistrationEntity entity = toEntity(registration);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException duplicated) {
            throw new NexoraException(
                    PluginErrorCode.PLUGIN_ID_DUPLICATE,
                    "已存在同 pluginId 的登记：" + registration.pluginId().value());
        }
        return toDomain(entity);
    }

    @Override
    public Optional<PluginRegistration> updateWithVersion(PluginRegistration registration) {
        if (registration.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带标识（id 不能为空）");
        }
        long expected = registration.lockVersion();
        PluginRegistrationEntity entity = toEntity(registration);
        entity.setLockVersion(expected + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PLUGIN_REGISTRATION_ENTITY.ID.eq(registration.id()))
                .and(PLUGIN_REGISTRATION_ENTITY.LOCK_VERSION.eq(expected));
        if (mapper.updateByQuery(entity, false, wrapper) == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    @Override
    public int delete(long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PLUGIN_REGISTRATION_ENTITY.ID.eq(id));
        return mapper.deleteByQuery(wrapper);
    }

    private QueryWrapper baseQuery(String extensionPoint, Boolean enabled) {
        QueryWrapper query = QueryWrapper.create().from(PLUGIN_REGISTRATION_ENTITY);
        if (extensionPoint != null && !extensionPoint.isBlank()) {
            query.and(PLUGIN_REGISTRATION_ENTITY.EXTENSION_POINT_CODE.eq(extensionPoint.trim()));
        }
        if (enabled != null) {
            query.and(PLUGIN_REGISTRATION_ENTITY.ENABLED.eq(enabled));
        }
        return query;
    }

    private PluginRegistrationEntity toEntity(PluginRegistration registration) {
        PluginRegistrationEntity entity = new PluginRegistrationEntity();
        entity.setId(registration.id());
        entity.setTenantId(PLATFORM_TENANT);
        entity.setPluginId(registration.pluginId().value());
        entity.setName(registration.name().value());
        entity.setPluginVersion(registration.version().value());
        entity.setAuthor(registration.author().value());
        entity.setApiVersion(registration.apiVersion().wireValue());
        entity.setDependencies(json.writeList(registration.dependencies()));
        entity.setPermissions(json.writeList(
                registration.permissions().stream().map(permission -> permission.value()).toList()));
        entity.setExtensionPointCode(registration.extensionPointCode().value());
        entity.setImplementationClass(registration.implementationClass().value());
        entity.setEnabled(registration.enabled());
        entity.setValidatedAt(registration.validatedAt());
        entity.setValidationMessage(registration.validationMessage());
        entity.setLockVersion(registration.lockVersion());
        entity.setCreatedAt(registration.createdAt());
        entity.setUpdatedAt(registration.updatedAt());
        return entity;
    }

    private PluginRegistration toDomain(PluginRegistrationEntity entity) {
        return PluginRegistration.restore(
                entity.getId(),
                entity.getTenantId() == null ? PLATFORM_TENANT : entity.getTenantId(),
                entity.getPluginId(),
                entity.getName(),
                entity.getPluginVersion(),
                entity.getAuthor(),
                entity.getApiVersion(),
                json.readList(entity.getDependencies()),
                json.readList(entity.getPermissions()),
                entity.getExtensionPointCode(),
                entity.getImplementationClass(),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getValidatedAt(),
                entity.getValidationMessage(),
                entity.getLockVersion() == null ? 0L : entity.getLockVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
