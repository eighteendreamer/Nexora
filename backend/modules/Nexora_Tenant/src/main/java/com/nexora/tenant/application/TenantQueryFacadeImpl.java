package com.nexora.tenant.application;

import com.nexora.tenant.api.TenantQueryFacade;
import com.nexora.tenant.api.TenantSnapshot;
import com.nexora.tenant.domain.model.FeatureKey;
import com.nexora.tenant.domain.model.SettingKey;
import com.nexora.tenant.domain.model.Tenant;
import com.nexora.tenant.domain.model.TenantMember;
import com.nexora.tenant.domain.model.TenantStatus;
import com.nexora.tenant.domain.repository.TenantFeatureRepository;
import com.nexora.tenant.domain.repository.TenantMemberRepository;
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
    private final TenantMemberRepository memberRepository;

    public TenantQueryFacadeImpl(
            TenantRepository tenantRepository,
            TenantSettingRepository settingRepository,
            TenantFeatureRepository featureRepository,
            TenantMemberRepository memberRepository) {
        this.tenantRepository = tenantRepository;
        this.settingRepository = settingRepository;
        this.featureRepository = featureRepository;
        this.memberRepository = memberRepository;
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

    @Override
    public List<Long> listActiveOwnerUserIds(long tenantId) {
        // ⚠️ 只取**生效中的所有者**：状态过滤已在 findActiveByTenant 的 SQL 里，
        //    这里的 isOwner() 是**领域层再筛一遍** —— 两者管的是不同的事
        //    （「这条成员记录还有效吗」 vs 「这个人的角色是不是所有者」）。
        return memberRepository.findActiveByTenant(tenantId).stream()
                .filter(TenantMember::isOwner)
                .map(TenantMember::getUserId)
                // ⚠️ flatMap + Optional::stream：转换不了的账号**跳过**而不是抛
                //    —— 见接口上的判据（别人的脏数据不该让 M20 起不来）。
                .map(TenantQueryFacadeImpl::parseUserId)
                .flatMap(Optional::stream)
                .distinct()
                .toList();
    }

    /**
     * 把 M01 的字符串账号标识转成 M03 的数值账号 id。
     *
     * @param userId 账号标识（字符串）
     * @return 数值 id；非数值时为空
     */
    private static Optional<Long> parseUserId(String userId) {
        try {
            return Optional.of(Long.parseLong(userId.trim()));
        } catch (NumberFormatException notNumeric) {
            // ⚠️ 刻意不记日志：本类没有 Logger，而这里每启动一次就会刷一行 ——
            //    调用方（M20 的初始化器）会按「拿到的所有者个数」判断要不要 WARN，
            //    那里有上下文（哪个租户），这里没有。
            return Optional.empty();
        }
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
