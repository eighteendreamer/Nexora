package com.nexora.tenant.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nexora.tenant.domain.model.MemberType;
import com.nexora.tenant.domain.model.TenantMember;
import com.nexora.tenant.domain.repository.TenantFeatureRepository;
import com.nexora.tenant.domain.repository.TenantMemberRepository;
import com.nexora.tenant.domain.repository.TenantRepository;
import com.nexora.tenant.domain.repository.TenantSettingRepository;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link TenantQueryFacadeImpl} 的单元测试 —— 只覆盖 <strong>O-59 新增的那个方法</strong>。
 *
 * <h2>⚠️ 为什么只测一个方法</h2>
 * <p>本类其余方法在 {@code TenantApiIntegrationTest} / {@code TenantRepositoryIntegrationTest}
 * 里已经过真实链路（含 SQL 与状态过滤）。新增的
 * {@link TenantQueryFacadeImpl#listActiveOwnerUserIds} 是<strong>为 M20 的告警预置</strong>
 * 加的平台级读路径，它的两个判据<strong>只能在单测里说清</strong>：
 * <ol>
 *   <li><strong>只取 {@code OWNER}</strong> —— 管理员与普通成员不该收到平台告警；</li>
 *   <li><strong>非数值账号跳过而不是抛</strong> —— 那是别人的脏数据，
 *       不该让 M20 的启动初始化失败。</li>
 * </ol>
 *
 * <h2>⚠️ 为什么不走真实库</h2>
 * <p>「只取 OWNER」这件事由 {@link TenantMemberRepository#findActiveByTenant} 的
 * {@code status = ACTIVE} 与领域对象的 {@code memberType} 共同决定 ——
 * 前者已有集成用例守着，后者是本类<strong>新写的过滤</strong>。
 * 用桩把「仓储返回了什么」钉死，才测得出「本类有没有再筛一遍」。
 */
@DisplayName("M01 TenantQueryFacadeImpl（O-59 新增的所有者查询）")
class TenantQueryFacadeImplTest {

    private static final long TENANT = 7L;

    private final TenantMemberRepository memberRepository = mock(TenantMemberRepository.class);

    private final TenantQueryFacadeImpl facade = new TenantQueryFacadeImpl(
            mock(TenantRepository.class),
            mock(TenantSettingRepository.class),
            mock(TenantFeatureRepository.class),
            memberRepository);

    @Test
    @DisplayName("① 只返回所有者，管理员与普通成员被排除")
    void 只返回所有者() {
        when(memberRepository.findActiveByTenant(TENANT))
                .thenReturn(List.of(
                        member("11", MemberType.OWNER),
                        member("12", MemberType.ADMIN),
                        member("13", MemberType.MEMBER),
                        member("14", MemberType.OWNER)));

        assertThat(facade.listActiveOwnerUserIds(TENANT))
                .as("管理员与普通成员不该收到平台告警 —— 告警收件人是「这个租户的负责人」")
                .containsExactly(11L, 14L);
    }

    @Test
    @DisplayName("② 非数值账号被跳过，不抛异常")
    void 非数值账号被跳过() {
        when(memberRepository.findActiveByTenant(TENANT))
                .thenReturn(List.of(
                        member("u-legacy", MemberType.OWNER), member("21", MemberType.OWNER)));

        // ⚠️ 这是**别人的脏数据**（M01 的 userId 是字符串，M03 的账号 id 是数字）——
        //    一个转换不了的账号不该让 M20 的启动初始化失败。
        //    M03 的 TenantProvisioningService 对同一情形也是跳过 + WARN。
        assertThat(facade.listActiveOwnerUserIds(TENANT)).containsExactly(21L);
    }

    @Test
    @DisplayName("③ 没有成员时返回空列表（不是 null）")
    void 没有成员返回空() {
        when(memberRepository.findActiveByTenant(TENANT)).thenReturn(List.of());

        assertThat(facade.listActiveOwnerUserIds(TENANT)).isEmpty();
    }

    @Test
    @DisplayName("④ 所有者全部是非数值账号时返回空列表")
    void 全部非数值返回空() {
        when(memberRepository.findActiveByTenant(TENANT))
                .thenReturn(List.of(member("u-1", MemberType.OWNER)));

        assertThat(facade.listActiveOwnerUserIds(TENANT)).isEmpty();
    }

    /**
     * 造一个成员。
     *
     * @param userId     账号标识（M01 里是字符串）
     * @param memberType 成员类型
     * @return 成员聚合
     */
    private static TenantMember member(String userId, MemberType memberType) {
        return TenantMember.create(TENANT, userId, memberType, "test");
    }
}
