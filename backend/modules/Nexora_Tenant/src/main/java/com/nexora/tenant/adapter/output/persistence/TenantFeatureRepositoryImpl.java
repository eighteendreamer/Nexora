package com.nexora.tenant.adapter.output.persistence;

import static com.nexora.tenant.adapter.output.persistence.entity.table.TenantFeatureEntityTableDef.TENANT_FEATURE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.tenant.adapter.output.persistence.entity.TenantFeatureEntity;
import com.nexora.tenant.adapter.output.persistence.mapper.TenantFeatureMapper;
import com.nexora.tenant.domain.model.FeatureKey;
import com.nexora.tenant.domain.model.TenantFeature;
import com.nexora.tenant.domain.repository.TenantFeatureRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/** 租户功能开关仓储实现。 */
@Repository
public class TenantFeatureRepositoryImpl implements TenantFeatureRepository {

    private final TenantFeatureMapper tenantFeatureMapper;

    public TenantFeatureRepositoryImpl(TenantFeatureMapper tenantFeatureMapper) {
        this.tenantFeatureMapper = tenantFeatureMapper;
    }

    @Override
    public TenantFeature save(TenantFeature feature) {
        TenantFeatureEntity entity = toEntity(feature);
        if (entity.getId() == null) {
            tenantFeatureMapper.insert(entity);
            feature.assignId(entity.getId());
        } else {
            tenantFeatureMapper.update(entity, false);
        }
        return feature;
    }

    @Override
    public Optional<TenantFeature> findByTenantAndKey(long tenantId, FeatureKey featureKey) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TENANT_FEATURE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TENANT_FEATURE_ENTITY.FEATURE_KEY.eq(featureKey.value()));
        return Optional.ofNullable(tenantFeatureMapper.selectOneByQuery(wrapper))
                .map(TenantFeatureRepositoryImpl::toDomain);
    }

    @Override
    public List<TenantFeature> findByTenant(long tenantId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TENANT_FEATURE_ENTITY.TENANT_ID.eq(tenantId))
                .orderBy(TENANT_FEATURE_ENTITY.FEATURE_KEY.asc());
        return tenantFeatureMapper.selectListByQuery(wrapper).stream()
                .map(TenantFeatureRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public long countEnabledByTenant(long tenantId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TENANT_FEATURE_ENTITY.TENANT_ID.eq(tenantId))
                .and(TENANT_FEATURE_ENTITY.ENABLED.eq(true));
        return tenantFeatureMapper.selectCountByQuery(wrapper);
    }

    private static TenantFeatureEntity toEntity(TenantFeature feature) {
        TenantFeatureEntity entity = new TenantFeatureEntity();
        entity.setId(feature.getId());
        entity.setTenantId(feature.getTenantId());
        entity.setFeatureKey(feature.getFeatureKey().value());
        entity.setEnabled(feature.isEnabled());
        entity.setConfig(feature.getConfig());
        entity.setCreatedAt(feature.getCreatedAt());
        entity.setCreatedBy(feature.getCreatedBy());
        entity.setUpdatedAt(feature.getUpdatedAt());
        entity.setUpdatedBy(feature.getUpdatedBy());
        return entity;
    }

    private static TenantFeature toDomain(TenantFeatureEntity entity) {
        return TenantFeature.rehydrate(
                entity.getId(),
                entity.getTenantId(),
                FeatureKey.of(entity.getFeatureKey()),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getConfig(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
