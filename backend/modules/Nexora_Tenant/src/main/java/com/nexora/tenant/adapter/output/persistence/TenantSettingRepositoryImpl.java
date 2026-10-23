package com.nexora.tenant.adapter.output.persistence;

import static com.nexora.tenant.adapter.output.persistence.entity.table.TenantSettingEntityTableDef.TENANT_SETTING_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.tenant.adapter.output.persistence.entity.TenantSettingEntity;
import com.nexora.tenant.adapter.output.persistence.mapper.TenantSettingMapper;
import com.nexora.tenant.domain.model.SettingKey;
import com.nexora.tenant.domain.model.SettingValue;
import com.nexora.tenant.domain.model.SettingValueType;
import com.nexora.tenant.domain.model.TenantSetting;
import com.nexora.tenant.domain.repository.TenantSettingRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/** 租户配置仓储实现。 */
@Repository
public class TenantSettingRepositoryImpl implements TenantSettingRepository {

    private final TenantSettingMapper tenantSettingMapper;

    public TenantSettingRepositoryImpl(TenantSettingMapper tenantSettingMapper) {
        this.tenantSettingMapper = tenantSettingMapper;
    }

    @Override
    public TenantSetting save(TenantSetting setting) {
        TenantSettingEntity entity = toEntity(setting);
        if (entity.getId() == null) {
            tenantSettingMapper.insert(entity);
            setting.assignId(entity.getId());
        } else {
            tenantSettingMapper.update(entity, false);
        }
        return setting;
    }

    @Override
    public Optional<TenantSetting> findByTenantAndKey(long tenantId, SettingKey key) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TENANT_SETTING_ENTITY.TENANT_ID.eq(tenantId))
                .and(TENANT_SETTING_ENTITY.SETTING_KEY.eq(key.value()));
        return Optional.ofNullable(tenantSettingMapper.selectOneByQuery(wrapper))
                .map(TenantSettingRepositoryImpl::toDomain);
    }

    @Override
    public List<TenantSetting> findByTenant(long tenantId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TENANT_SETTING_ENTITY.TENANT_ID.eq(tenantId))
                .orderBy(TENANT_SETTING_ENTITY.SETTING_KEY.asc());
        return tenantSettingMapper.selectListByQuery(wrapper).stream()
                .map(TenantSettingRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public boolean deleteByTenantAndKey(long tenantId, SettingKey key) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TENANT_SETTING_ENTITY.TENANT_ID.eq(tenantId))
                .and(TENANT_SETTING_ENTITY.SETTING_KEY.eq(key.value()));
        return tenantSettingMapper.deleteByQuery(wrapper) > 0;
    }

    @Override
    public long countByTenant(long tenantId) {
        QueryWrapper wrapper =
                QueryWrapper.create().where(TENANT_SETTING_ENTITY.TENANT_ID.eq(tenantId));
        return tenantSettingMapper.selectCountByQuery(wrapper);
    }

    private static TenantSettingEntity toEntity(TenantSetting setting) {
        TenantSettingEntity entity = new TenantSettingEntity();
        entity.setId(setting.getId());
        entity.setTenantId(setting.getTenantId());
        entity.setSettingKey(setting.getKey().value());
        entity.setSettingValue(setting.getValue().raw());
        entity.setValueType(setting.getValue().type().name());
        entity.setCreatedAt(setting.getCreatedAt());
        entity.setCreatedBy(setting.getCreatedBy());
        entity.setUpdatedAt(setting.getUpdatedAt());
        entity.setUpdatedBy(setting.getUpdatedBy());
        return entity;
    }

    private static TenantSetting toDomain(TenantSettingEntity entity) {
        return TenantSetting.rehydrate(
                entity.getId(),
                entity.getTenantId(),
                SettingKey.of(entity.getSettingKey()),
                new SettingValue(
                        entity.getSettingValue(), SettingValueType.valueOf(entity.getValueType())),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
