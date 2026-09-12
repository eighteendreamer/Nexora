package com.nexora.tenant;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.tenant.domain.model.FeatureKey;
import com.nexora.tenant.domain.model.MemberStatus;
import com.nexora.tenant.domain.model.MemberType;
import com.nexora.tenant.domain.model.SettingKey;
import com.nexora.tenant.domain.model.SettingValue;
import com.nexora.tenant.domain.model.Tenant;
import com.nexora.tenant.domain.model.TenantCode;
import com.nexora.tenant.domain.model.TenantFeature;
import com.nexora.tenant.domain.model.TenantMember;
import com.nexora.tenant.domain.model.TenantName;
import com.nexora.tenant.domain.model.TenantSetting;
import com.nexora.tenant.domain.repository.TenantFeatureRepository;
import com.nexora.tenant.domain.repository.TenantMemberRepository;
import com.nexora.tenant.domain.repository.TenantRepository;
import com.nexora.tenant.domain.repository.TenantSettingRepository;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * 租户仓储集成测试。
 *
 * <p>对应设计文档 {@code 09-test-plan.md} 第 3.2 节。运行在独立的 {@code nexora_test}
 * 库上（见 {@code application-integration.yml}），每个用例在事务中执行并回滚，
 * 保证互不影响。
 *
 * <p>放在 Nexora_App 而非 Nexora_Tenant：集成测试需要完整的 Spring 上下文
 * （数据源、Flyway、MyBatis-Flex 装配），而模块自身不应依赖启动模块。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("integration")
@Transactional
class TenantRepositoryIntegrationTest {

    private static final String OPERATOR = "integration-test";

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private TenantMemberRepository memberRepository;

    @Autowired
    private TenantSettingRepository settingRepository;

    @Autowired
    private TenantFeatureRepository featureRepository;

    private static TenantCode 唯一编码() {
        return TenantCode.of("t-" + UUID.randomUUID().toString().substring(0, 8));
    }

    private Tenant 落库租户() {
        Tenant tenant = Tenant.create(唯一编码(), TenantName.of("集成测试租户"), null, OPERATOR);
        return tenantRepository.save(tenant);
    }

    @Test
    @DisplayName("保存后可按键与编码查询，且主键被回填")
    void 保存后可查询() {
        Tenant saved = 落库租户();

        assertThat(saved.getId()).isNotNull().isPositive();
        assertThat(tenantRepository.findById(saved.getId()))
                .isPresent()
                .get()
                .extracting(t -> t.getCode().value())
                .isEqualTo(saved.getCode().value());
        assertThat(tenantRepository.findByCode(saved.getCode())).isPresent();
    }

    @Test
    @DisplayName("编码存在性判断应生效")
    void 编码存在性判断() {
        Tenant saved = 落库租户();

        assertThat(tenantRepository.existsByCode(saved.getCode())).isTrue();
        assertThat(tenantRepository.existsByCode(唯一编码())).isFalse();
    }

    @Test
    @DisplayName("未找到时应返回空而不抛异常")
    void 未找到返回空() {
        assertThat(tenantRepository.findById(999_999_999L)).isEmpty();
        assertThat(tenantRepository.findByCode(TenantCode.of("not-exist-xyz"))).isEmpty();
    }

    @Test
    @DisplayName("成员可保存并按租户与用户查询")
    void 成员可保存并查询() {
        Tenant tenant = 落库租户();
        TenantMember owner =
                memberRepository.save(TenantMember.create(tenant.getId(), "u-owner", MemberType.OWNER, OPERATOR));

        assertThat(memberRepository.findByTenantAndUser(tenant.getId(), "u-owner"))
                .isPresent()
                .get()
                .extracting(TenantMember::getMemberType)
                .isEqualTo(MemberType.OWNER);
        assertThat(memberRepository.countActiveOwners(tenant.getId())).isEqualTo(1L);
        assertThat(owner.isActive()).isTrue();
    }

    @Test
    @DisplayName("成员移除后所有者计数应减少，但记录仍可查到")
    void 成员软删除() {
        Tenant tenant = 落库租户();
        TenantMember member =
                memberRepository.save(TenantMember.create(tenant.getId(), "u-1", MemberType.OWNER, OPERATOR));

        member.remove("离职", OPERATOR);
        memberRepository.save(member);

        assertThat(memberRepository.countActiveOwners(tenant.getId())).isZero();
        assertThat(memberRepository.findByTenantAndUser(tenant.getId(), "u-1"))
                .isPresent()
                .get()
                .extracting(TenantMember::getStatus)
                .isEqualTo(MemberStatus.REMOVED);
        assertThat(memberRepository.findActiveByTenant(tenant.getId())).isEmpty();
    }

    @Test
    @DisplayName("查询用户所属租户应返回其生效成员关系对应的租户")
    void 查询用户所属租户() {
        Tenant tenant = 落库租户();
        memberRepository.save(TenantMember.create(tenant.getId(), "u-multi", MemberType.ADMIN, OPERATOR));

        assertThat(memberRepository.findActiveTenantIdsByUser("u-multi"))
                .contains(tenant.getId());
        assertThat(memberRepository.findActiveTenantIdsByUser("u-nobody")).isEmpty();
    }

    @Test
    @DisplayName("不同租户可使用同名配置键，互不覆盖")
    void 配置按租户隔离() {
        Tenant tenantA = 落库租户();
        Tenant tenantB = 落库租户();
        SettingKey key = SettingKey.of("tenant.profile.timezone");

        settingRepository.save(TenantSetting.create(
                tenantA.getId(), key, SettingValue.ofString("Asia/Tokyo"), OPERATOR));
        settingRepository.save(TenantSetting.create(
                tenantB.getId(), key, SettingValue.ofString("Europe/Paris"), OPERATOR));

        assertThat(settingRepository.findByTenantAndKey(tenantA.getId(), key))
                .isPresent()
                .get()
                .extracting(s -> s.getValue().raw())
                .isEqualTo("Asia/Tokyo");
        assertThat(settingRepository.findByTenantAndKey(tenantB.getId(), key))
                .isPresent()
                .get()
                .extracting(s -> s.getValue().raw())
                .isEqualTo("Europe/Paris");
    }

    @Test
    @DisplayName("配置删除应返回是否确实删除，删除后查询为空")
    void 配置可删除() {
        Tenant tenant = 落库租户();
        SettingKey key = SettingKey.of("tenant.profile.locale");
        settingRepository.save(
                TenantSetting.create(tenant.getId(), key, SettingValue.ofString("zh-CN"), OPERATOR));

        assertThat(settingRepository.deleteByTenantAndKey(tenant.getId(), key)).isTrue();
        assertThat(settingRepository.findByTenantAndKey(tenant.getId(), key)).isEmpty();
        // 再次删除应返回 false，而不是报错
        assertThat(settingRepository.deleteByTenantAndKey(tenant.getId(), key)).isFalse();
    }

    @Test
    @DisplayName("租户 A 的开关不影响租户 B")
    void 开关按租户隔离() {
        Tenant tenantA = 落库租户();
        Tenant tenantB = 落库租户();
        FeatureKey key = FeatureKey.of("server-terminal");

        featureRepository.save(TenantFeature.create(tenantA.getId(), key, true, null, OPERATOR));
        featureRepository.save(TenantFeature.create(tenantB.getId(), key, false, null, OPERATOR));

        assertThat(featureRepository.countEnabledByTenant(tenantA.getId())).isEqualTo(1L);
        assertThat(featureRepository.countEnabledByTenant(tenantB.getId())).isZero();
        assertThat(featureRepository.findByTenantAndKey(tenantB.getId(), key))
                .isPresent()
                .get()
                .extracting(TenantFeature::isEnabled)
                .isEqualTo(false);
    }

    @Test
    @DisplayName("分页查询应支持状态筛选与关键字匹配")
    void 分页查询() {
        Tenant tenant = 落库租户();
        String code = tenant.getCode().value();

        var byKeyword = tenantRepository.page(null, code, 1, 10);
        assertThat(byKeyword.items()).extracting(t -> t.getCode().value()).contains(code);
        assertThat(byKeyword.total()).isPositive();

        var byStatus = tenantRepository.page(
                com.nexora.tenant.domain.model.TenantStatus.ACTIVE, code, 1, 10);
        assertThat(byStatus.items()).isNotEmpty();

        var byArchived = tenantRepository.page(
                com.nexora.tenant.domain.model.TenantStatus.ARCHIVED, code, 1, 10);
        assertThat(byArchived.items()).isEmpty();
    }

    @Test
    @DisplayName("租户状态变更应持久化")
    void 状态变更应持久化() {
        Tenant tenant = 落库租户();
        tenant.disable("集成测试", OPERATOR);
        tenantRepository.save(tenant);

        assertThat(tenantRepository.findById(tenant.getId()))
                .isPresent()
                .get()
                .extracting(t -> t.getStatus().name())
                .isEqualTo("DISABLED");
    }
}
