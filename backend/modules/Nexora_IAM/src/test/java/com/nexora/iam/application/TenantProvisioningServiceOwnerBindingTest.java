package com.nexora.iam.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.RoleName;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.UserRole;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.iam.domain.repository.UserRoleRepository;
import com.nexora.iam.testsupport.FallbackRoleRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/**
 * ⚠️ 租户所有者<b>只能</b>绑到本租户自己的 {@code TENANT_OWNER}（{@code OPEN-DECISIONS.md} O-68）。
 *
 * <h2>这条守卫防的是什么</h2>
 * <p>{@code TenantProvisioningService#provisionTenantOwner} 原实现用
 * {@code findByCode(tenantId, TENANT_OWNER)} 取角色 —— 而它的语义是
 * 「本租户优先，其次平台模板（{@code tenant_id = 0}）」。于是<b>取不到自己的副本时</b>
 * 会安静地拿到<b>模板行</b>，并把 {@code iam_user_role.role_id} 写成模板的 id。
 *
 * <p>后果是提权，不是「少一条分配」：模板 {@code TENANT_OWNER} 里含
 * {@code tenant:platform:manage}，于是<b>每个租户所有者都能跨租户读/改/启停/归档任意租户</b>。
 * 2026-11-01 实测：租户 2 的所有者 {@code GET /tenants/2/features} 与
 * {@code PUT /tenants/2/settings/...} 均 200，且真的写进了 {@code core.tenant_setting}。
 *
 * <h2>⚠️ 成对：不许绑模板 + 必须绑自己的</h2>
 * <p>只断言「取不到副本时不绑」时，把整个方法改成恒返回空也能过 ——
 * 而后果是<b>新租户永远没有所有者</b>（租户开通后没人能管，且不报错）。
 * 因此另有一条用例钉住「有副本时绑的是<b>副本</b>，不是模板」。
 */
@DisplayName("⚠️ 租户所有者只绑本租户自己的角色（O-68）")
class TenantProvisioningServiceOwnerBindingTest {

    private static final long TENANT = 42L;
    private static final long USER_ID = 900L;
    private static final String OWNER_CODE = "TENANT_OWNER";

    private FallbackRoleRepository roleRepository;
    private UserRepository userRepository;
    private UserRoleRepository userRoleRepository;
    private ApplicationEventPublisher eventPublisher;
    private AuditEventPublisher auditPublisher;
    private TenantProvisioningService service;

    @BeforeEach
    void setUp() {
        roleRepository = new FallbackRoleRepository();
        userRepository = mock(UserRepository.class);
        userRoleRepository = mock(UserRoleRepository.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        auditPublisher = mock(AuditEventPublisher.class);
        service =
                new TenantProvisioningService(
                        userRepository,
                        roleRepository,
                        userRoleRepository,
                        eventPublisher,
                        auditPublisher);
    }

    /** 平台模板（{@code tenant_id = 0}）—— 缺陷的触发条件。 */
    private long givenPlatformTemplate() {
        Role template =
                roleRepository.save(
                        Role.createBuiltIn(
                                RoleCode.of(OWNER_CODE),
                                RoleName.of("租户所有者"),
                                RoleScope.TENANT,
                                "平台模板",
                                "system"));
        return template.getId();
    }

    /** 本租户自己的副本。 */
    private long givenTenantCopy() {
        Role copy =
                roleRepository.save(
                        Role.createBuiltInForTenant(
                                TENANT,
                                RoleCode.of(OWNER_CODE),
                                RoleName.of("租户所有者"),
                                RoleScope.TENANT,
                                "租户副本",
                                "system"));
        return copy.getId();
    }

    private void givenUserExists() {
        when(userRepository.findById(TENANT, USER_ID)).thenReturn(Optional.of(mock(User.class)));
    }

    @Test
    @DisplayName("⚠️⚠️ 本租户没有副本时<b>不绑</b>模板角色（宁可没有所有者，也不能给平台权限）")
    void 无副本时不绑模板角色() {
        givenPlatformTemplate();
        givenUserExists();
        // ⚠️ lenient：正确实现下这条桩**不会被用到**（方法在「取角色」那一步就返回了）。
        //    但没有它时，绑了模板的实现会走到 save → 返回 null → Optional.of NPE，
        //    于是用例红在「桩没打」，而不是红在「绑错了角色」——那是**为错误的理由变红**，
        //    看报告的人得不到任何关于缺陷的信息。
        lenient()
                .when(userRoleRepository.save(any(UserRole.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Optional<UserRole> result = service.provisionTenantOwner(TENANT, String.valueOf(USER_ID));

        assertThat(result)
                .as("拿到了分配 ⇒ 说明取角色时回落到平台模板，用户实际持有的是平台管理员的角色")
                .isEmpty();
        // ⚠️ 三处一起断：不写分配、不发事件、不写审计 —— 任何一处漏掉都会留下
        //    「权限已生效但没有任何记录」的状态。
        verify(userRoleRepository, never()).save(any());
        verify(eventPublisher, never()).publishEvent(any());
        verify(auditPublisher, never()).publish(any());
    }

    @Test
    @DisplayName("⚠️ 成对：有副本时绑的是<b>副本</b>，不是模板（roleId 必须是本租户那一个）")
    void 有副本时绑本租户角色() {
        long templateId = givenPlatformTemplate();
        long copyId = givenTenantCopy();
        givenUserExists();
        when(userRoleRepository.existsByUserAndRole(TENANT, USER_ID, copyId, TENANT))
                .thenReturn(false);
        when(userRoleRepository.save(any(UserRole.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Optional<UserRole> result = service.provisionTenantOwner(TENANT, String.valueOf(USER_ID));

        assertThat(result).as("有副本却拿不到分配 ⇒ 新租户开通后没人能管（且不报错）").isPresent();

        ArgumentCaptor<UserRole> captor = ArgumentCaptor.forClass(UserRole.class);
        verify(userRoleRepository).save(captor.capture());
        UserRole saved = captor.getValue();
        assertThat(saved.roleId())
                .as("绑到了平台模板的角色 id ⇒ 用户拿到 tenant:platform:manage，可跨租户操作")
                .isEqualTo(copyId)
                .isNotEqualTo(templateId);
        assertThat(saved.tenantId()).as("分配必须落在本租户名下").isEqualTo(TENANT);
        assertThat(saved.userId()).isEqualTo(USER_ID);
    }

    @Test
    @DisplayName("幂等：分配已存在时直接返回空，不重复写")
    void 已有分配时不重复写() {
        givenPlatformTemplate();
        long copyId = givenTenantCopy();
        givenUserExists();
        when(userRoleRepository.existsByUserAndRole(TENANT, USER_ID, copyId, TENANT))
                .thenReturn(true);

        assertThat(service.provisionTenantOwner(TENANT, String.valueOf(USER_ID)))
                .as("分配已存在仍返回一条新分配 ⇒ 事件重复投递会造出第二条")
                .isEmpty();
        verify(userRoleRepository, never()).save(any());
    }
}
