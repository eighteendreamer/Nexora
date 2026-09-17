package com.nexora.system.adapter.output.persistence;

import static com.nexora.system.adapter.output.persistence.entity.table.FeatureFlagEntityTableDef.FEATURE_FLAG_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.system.adapter.output.persistence.entity.FeatureFlagEntity;
import com.nexora.system.adapter.output.persistence.mapper.FeatureFlagMapper;
import com.nexora.system.domain.model.FeatureFlag;
import com.nexora.system.domain.model.FlagCode;
import com.nexora.system.domain.repository.FeatureFlagRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 功能开关仓储实现（MyBatis-Flex）。
 *
 * <p>与系统参数同理：平台默认（{@code tenant_id = 0}）与租户配置同表，
 * 所有方法显式带 {@code tenantId}。
 *
 * <p><strong>本仓储只负责存取状态，不负责判定</strong>：「平台硬关时租户配置不生效」
 * 的回落语义只允许存在于 {@code ConfigResolver}，在此处再实现一遍迟早会出现两套判定。
 */
@Repository
public class FeatureFlagRepositoryImpl implements FeatureFlagRepository {

    private final FeatureFlagMapper featureFlagMapper;

    /**
     * 构造仓储实现。
     *
     * @param featureFlagMapper 功能开关 Mapper
     */
    public FeatureFlagRepositoryImpl(FeatureFlagMapper featureFlagMapper) {
        this.featureFlagMapper = featureFlagMapper;
    }

    @Override
    public FeatureFlag save(FeatureFlag flag) {
        Instant now = Instant.now();
        FeatureFlagEntity existing = featureFlagMapper.selectOneByQuery(byCode(flag));
        if (existing == null) {
            FeatureFlagEntity entity = new FeatureFlagEntity();
            entity.setTenantId(flag.tenantId());
            entity.setFlagCode(flag.code().value());
            entity.setEnabled(flag.enabled());
            entity.setDescription(flag.description());
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            featureFlagMapper.insert(entity);
            return flag;
        }
        existing.setEnabled(flag.enabled());
        existing.setDescription(flag.description());
        existing.setUpdatedAt(now);
        featureFlagMapper.update(existing, false);
        return flag;
    }

    @Override
    public Optional<FeatureFlag> find(long tenantId, FlagCode code) {
        FeatureFlagEntity entity = featureFlagMapper.selectOneByQuery(byCode(tenantId, code.value()));
        return Optional.ofNullable(entity).map(FeatureFlagRepositoryImpl::toDomain);
    }

    @Override
    public List<FeatureFlag> findAll(long tenantId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(FEATURE_FLAG_ENTITY.TENANT_ID.eq(tenantId))
                .orderBy(FEATURE_FLAG_ENTITY.FLAG_CODE.asc());
        return featureFlagMapper.selectListByQuery(wrapper).stream()
                .map(FeatureFlagRepositoryImpl::toDomain)
                .toList();
    }

    private static QueryWrapper byCode(FeatureFlag flag) {
        return byCode(flag.tenantId(), flag.code().value());
    }

    private static QueryWrapper byCode(long tenantId, String flagCode) {
        return QueryWrapper.create()
                .where(FEATURE_FLAG_ENTITY.TENANT_ID.eq(tenantId))
                .and(FEATURE_FLAG_ENTITY.FLAG_CODE.eq(flagCode));
    }

    private static FeatureFlag toDomain(FeatureFlagEntity entity) {
        return FeatureFlag.of(
                entity.getTenantId(),
                FlagCode.of(entity.getFlagCode()),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getDescription());
    }
}
