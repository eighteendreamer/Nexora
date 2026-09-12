package com.nexora.tenant.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.tenant.application.query.ResolvedFeature;
import com.nexora.tenant.application.query.ResolvedSetting;
import com.nexora.tenant.domain.TenantErrorCode;
import com.nexora.tenant.domain.model.FeatureKey;
import com.nexora.tenant.domain.model.SettingKey;
import com.nexora.tenant.domain.model.Tenant;
import com.nexora.tenant.domain.model.TenantFeature;
import com.nexora.tenant.domain.model.TenantMember;
import com.nexora.tenant.domain.model.TenantSetting;
import com.nexora.tenant.domain.model.TenantStatus;
import com.nexora.tenant.domain.repository.PageSlice;
import com.nexora.tenant.domain.repository.TenantFeatureRepository;
import com.nexora.tenant.domain.repository.TenantMemberRepository;
import com.nexora.tenant.domain.repository.TenantRepository;
import com.nexora.tenant.domain.repository.TenantSettingRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 租户读用例。
 *
 * <p>读路径不加租户过滤的地方只有两处，且都是刻意的：
 * <ul>
 *   <li>{@link #listTenants} —— 平台管理员的跨租户列表</li>
 *   <li>{@link #myTenants} —— 租户切换器，只返回标识，不返回租户内部数据</li>
 * </ul>
 * 其余查询一律强制携带 tenantId（设计文档 05-permission-matrix.md 第 5 节）。
 */
@Service
@Transactional(readOnly = true)
public class TenantQueryService {

    private final TenantRepository tenantRepository;
    private final TenantMemberRepository memberRepository;
    private final TenantSettingRepository settingRepository;
    private final TenantFeatureRepository featureRepository;

    public TenantQueryService(
            TenantRepository tenantRepository,
            TenantMemberRepository memberRepository,
            TenantSettingRepository settingRepository,
            TenantFeatureRepository featureRepository) {
        this.tenantRepository = tenantRepository;
        this.memberRepository = memberRepository;
        this.settingRepository = settingRepository;
        this.featureRepository = featureRepository;
    }

    // ------------------------------------------------------------ 租户

    /**
     * 按主键查询租户。
     *
     * @param tenantId 租户标识
     * @return 租户
     * @throws NexoraException 租户不存在
     */
    public Tenant getTenant(long tenantId) {
        return tenantRepository
                .findById(tenantId)
                .orElseThrow(() -> new NexoraException(
                        TenantErrorCode.TENANT_NOT_FOUND, "租户不存在，id=" + tenantId));
    }

    /**
     * 分页查询租户（平台管理员视角，跨租户）。
     *
     * @param status     状态筛选，可为空
     * @param keyword    关键字，匹配编码或名称，可为空
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数
     * @return 分页结果
     */
    public PageSlice<Tenant> listTenants(
            TenantStatus status, String keyword, int pageNumber, int pageSize) {
        return tenantRepository.page(status, keyword, pageNumber, pageSize);
    }

    /**
     * 查询当前会话绑定的租户。
     *
     * @return 当前租户
     * @throws NexoraException 缺少租户上下文或租户不存在
     */
    public Tenant currentTenant() {
        return getTenant(TenantContext.requireId());
    }

    /**
     * 查询用户可访问的租户列表（租户切换器）。
     *
     * @param userId 用户标识
     * @return 生效中的租户列表
     */
    public List<Tenant> myTenants(String userId) {
        return memberRepository.findActiveTenantIdsByUser(userId).stream()
                .map(tenantRepository::findById)
                .flatMap(Optional::stream)
                .filter(Tenant::isAccessible)
                .toList();
    }

    // ------------------------------------------------------------ 配置

    /**
     * 查询租户配置的完整生效视图：代码默认值 与 租户覆盖的并集。
     *
     * <p>返回的是<strong>解析后</strong>的结果而非租户表里的原始行——
     * 前端需要一次拿到全部可配置项及其当前生效值与来源，
     * 而不是自己去拼默认值与覆盖值。
     *
     * @param tenantId 租户标识
     * @return 配置项列表，每项带来源
     */
    public List<ResolvedSetting> listSettings(long tenantId) {
        Map<String, ResolvedSetting> merged = new LinkedHashMap<>();
        TenantDefaults.SETTINGS.forEach((key, fallback) -> merged.put(
                key,
                new ResolvedSetting(
                        key,
                        fallback.value(),
                        fallback.type().name(),
                        ResolvedSetting.ValueSource.CODE)));

        for (TenantSetting setting : settingRepository.findByTenant(tenantId)) {
            String key = setting.getKey().value();
            merged.put(
                    key,
                    new ResolvedSetting(
                            key,
                            setting.getValue().raw(),
                            setting.getValue().type().name(),
                            ResolvedSetting.ValueSource.TENANT));
        }
        return List.copyOf(merged.values());
    }

    /**
     * 统计租户实际覆盖的配置项数量（不含继承默认值的项）。
     *
     * @param tenantId 租户标识
     * @return 覆盖数量
     */
    public long countOverriddenSettings(long tenantId) {
        return settingRepository.countByTenant(tenantId);
    }

    /**
     * 解析配置的生效值，租户未覆盖时回退到代码默认值。
     *
     * @param tenantId 租户标识
     * @param key      配置键
     * @return 解析结果，含来源
     * @throws NexoraException 配置键非法或既无租户值也无默认值
     */
    public ResolvedSetting resolveSetting(long tenantId, String key) {
        SettingKey settingKey = SettingKey.of(key);

        Optional<TenantSetting> tenantValue =
                settingRepository.findByTenantAndKey(tenantId, settingKey);
        if (tenantValue.isPresent()) {
            TenantSetting setting = tenantValue.get();
            return new ResolvedSetting(
                    settingKey.value(),
                    setting.getValue().raw(),
                    setting.getValue().type().name(),
                    ResolvedSetting.ValueSource.TENANT);
        }

        TenantDefaults.SettingDefault fallback = TenantDefaults.SETTINGS.get(settingKey.value());
        if (fallback == null) {
            throw new NexoraException(
                    TenantErrorCode.SETTING_NOT_FOUND,
                    "配置 " + settingKey.value() + " 在租户 " + tenantId + " 与代码默认值中均不存在");
        }
        return new ResolvedSetting(
                settingKey.value(),
                fallback.value(),
                fallback.type().name(),
                ResolvedSetting.ValueSource.CODE);
    }

    // ------------------------------------------------------------ 开关

    /**
     * 查询租户开关的完整生效视图：代码默认值 与 租户覆盖的并集。
     *
     * @param tenantId 租户标识
     * @return 开关列表，每项带来源
     */
    public List<ResolvedFeature> listFeatures(long tenantId) {
        Map<String, ResolvedFeature> merged = new LinkedHashMap<>();
        TenantDefaults.FEATURES.forEach((key, fallback) -> merged.put(
                key,
                new ResolvedFeature(
                        key, Boolean.TRUE.equals(fallback), null, ResolvedSetting.ValueSource.CODE)));

        for (TenantFeature feature : featureRepository.findByTenant(tenantId)) {
            String key = feature.getFeatureKey().value();
            merged.put(
                    key,
                    new ResolvedFeature(
                            key,
                            feature.isEnabled(),
                            feature.getConfig(),
                            ResolvedSetting.ValueSource.TENANT));
        }
        return List.copyOf(merged.values());
    }

    /**
     * 统计租户已启用的开关数量（按生效值计）。
     *
     * @param tenantId 租户标识
     * @return 已启用数量
     */
    public long countEnabledFeatures(long tenantId) {
        return listFeatures(tenantId).stream().filter(ResolvedFeature::enabled).count();
    }

    /**
     * 解析开关的生效状态，租户未配置时回退到代码默认值。
     *
     * @param tenantId   租户标识
     * @param featureKey 开关标识
     * @return 解析结果，含来源
     */
    public ResolvedFeature resolveFeature(long tenantId, String featureKey) {
        FeatureKey key = FeatureKey.of(featureKey);

        Optional<TenantFeature> tenantValue = featureRepository.findByTenantAndKey(tenantId, key);
        if (tenantValue.isPresent()) {
            TenantFeature feature = tenantValue.get();
            return new ResolvedFeature(
                    key.value(),
                    feature.isEnabled(),
                    feature.getConfig(),
                    ResolvedSetting.ValueSource.TENANT);
        }

        boolean fallback = Boolean.TRUE.equals(TenantDefaults.FEATURES.get(key.value()));
        return new ResolvedFeature(
                key.value(), fallback, null, ResolvedSetting.ValueSource.CODE);
    }

    // ------------------------------------------------------------ 成员

    /**
     * 查询租户生效中的成员。
     *
     * @param tenantId 租户标识
     * @return 成员列表
     */
    public List<TenantMember> listMembers(long tenantId) {
        return memberRepository.findActiveByTenant(tenantId);
    }

    /**
     * 统计租户生效中的所有者数量。
     *
     * @param tenantId 租户标识
     * @return 所有者数量
     */
    public long countActiveOwners(long tenantId) {
        return memberRepository.countActiveOwners(tenantId);
    }
}
