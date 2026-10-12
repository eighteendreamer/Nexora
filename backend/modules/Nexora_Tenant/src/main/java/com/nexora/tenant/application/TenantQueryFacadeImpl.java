package com.nexora.tenant.application;

import com.nexora.tenant.api.TenantQueryFacade;
import com.nexora.tenant.api.TenantSnapshot;
import com.nexora.tenant.domain.model.FeatureKey;
import com.nexora.tenant.domain.model.SettingKey;
import com.nexora.tenant.domain.model.Tenant;
import com.nexora.tenant.domain.model.TenantStatus;
import com.nexora.tenant.domain.repository.TenantFeatureRepository;
import com.nexora.tenant.domain.repository.TenantRepository;
import com.nexora.tenant.domain.repository.TenantSettingRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 租户查询门面实现。
 *
 * <p>刻意不复用 {@link TenantQueryService}：门面的语义是「查不到就返回空」，
 * 而查询用例对「配置不存在」是当作错误抛出的。两者的失败语义不同，
 * 强行复用会让一方扭曲自己的语义。
 */
@Service
@Transactional(readOnly = true)
public class TenantQueryFacadeImpl implements TenantQueryFacade {

    private final TenantRepository tenantRepository;
    private final TenantSettingRepository settingRepository;
    private final TenantFeatureRepository featureRepository;

    public TenantQueryFacadeImpl(
            TenantRepository tenantRepository,
            TenantSettingRepository settingRepository,
            TenantFeatureRepository featureRepository) {
        this.tenantRepository = tenantRepository;
        this.settingRepository = settingRepository;
        this.featureRepository = featureRepository;
    }

    @Override
    public Optional<TenantSnapshot> findById(long tenantId) {
        return tenantRepository.findById(tenantId).map(TenantQueryFacadeImpl::toSnapshot);
    }

    @Override
    public boolean isAccessible(long tenantId) {
        return tenantRepository.findById(tenantId).map(Tenant::isAccessible).orElse(false);
    }

    @Override
    public Optional<String> findSetting(long tenantId, String key) {
        SettingKey settingKey = SettingKey.of(key);
        return settingRepository
                .findByTenantAndKey(tenantId, settingKey)
                .map(setting -> setting.getValue().raw())
                .or(() -> Optional.ofNullable(TenantDefaults.SETTINGS.get(settingKey.value()))
                        .map(TenantDefaults.SettingDefault::value));
    }

    @Override
    public boolean isFeatureEnabled(long tenantId, String featureKey) {
        FeatureKey key = FeatureKey.of(featureKey);
        return featureRepository
                .findByTenantAndKey(tenantId, key)
                .map(feature -> feature.isEnabled())
                .orElseGet(() -> Boolean.TRUE.equals(TenantDefaults.FEATURES.get(key.value())));
    }

    @Override
    public List<Long> listActiveTenantIds(int pageNumber, int pageSize) {
        // ⚠️ 只返回**标识**，不返回 TenantSnapshot —— 见接口上的判据
        //    （「平台级方法只交钥匙的名字，不交钥匙能开的东西」）。
        // ⚠️ 复用既有的分页查询（它已经带排序与状态过滤），不新写一份 SQL。
        return tenantRepository
                .page(TenantStatus.ACTIVE, null, pageNumber, pageSize)
                .items()
                .stream()
                .map(Tenant::getId)
                .toList();
    }

    private static TenantSnapshot toSnapshot(Tenant tenant) {
        return new TenantSnapshot(
                tenant.getId(),
                tenant.getCode().value(),
                tenant.getName().value(),
                tenant.getStatus().name(),
                tenant.getExpiredAt(),
                tenant.isAccessible());
    }
}
