package com.nexora.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.application.RoleConsolidationService;
import com.nexora.iam.application.command.ConsolidateRoleCopiesCommand;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.RoleName;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.model.UserRole;
import com.nexora.iam.domain.repository.RolePermissionRepository;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.iam.domain.model.Email;
import com.nexora.iam.domain.model.Phone;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.Username;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.iam.domain.repository.UserRoleRepository;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import com.nexora.iam.domain.service.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code O-55} 收尾：把「角色副本」合并回「模板 + 覆盖行」。
 *
 * <h2>⚠️⚠️ 这条用例最要紧的一条断言</h2>
 * <p><b>裁剪不能丢</b>：租户如果把内置角色裁到只剩 2 个点，合并之后用户拿到的**必须还是那 2 个点**。
 * 合并的实现顺序是「① 先写覆盖行 → ② 再改挂用户 → ③ 最后删副本」，
 * 任何一步顺序错了都会让用户在某段时间里看到**更大的**权限集（越权窗口），或者永久丢掉裁剪。
 *
 * <h2>⚠️ 为什么断言「有效权限」而不是「表里有没有行」</h2>
 * <p>合并的目标是「用户实际拿到的权限不变，且以后能自动跟上新模块」。
 * 只断言表结构会把「结构对了但语义变了」判成通过（{@code MEMORY.md} 2.2①）。
 */
@Transactional
@DisplayName("O-55：角色副本合并回「模板 + 覆盖行」，且裁剪不丢")
class RoleConsolidationIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT = 9_600_970L;

    private static final String ROLE_CODE = "TENANT_OWNER";

    @Autowired
    private RoleConsolidationService consolidationService;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private RolePermissionRepository rolePermissionRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    /**
     * 造一个「老租户」：有副本、且被裁到只剩 2 个点。
     *
     * @return 副本的角色标识
     */
    private long 造副本并裁到两个点() {
        Role copy = roleRepository.save(Role.createBuiltInForTenant(
                TENANT,
                RoleCode.of(ROLE_CODE),
                RoleName.of("租户所有者"),
                RoleScope.TENANT,
                "集成测试：模拟老租户的副本",
                "integration-test"));
        rolePermissionRepository.replace(
                TENANT,
                copy.getId(),
                List.of(PermissionCode.of("tenant:view"), PermissionCode.of("iam:user:view")));
        return copy.getId();
    }

    private Set<String> 权限集(long tenantId, long roleId) {
        return rolePermissionRepository.findByRole(tenantId, roleId).stream()
                .map(PermissionCode::value)
                .collect(Collectors.toSet());
    }

    private long 平台模板角色() {
        return roleRepository.findByCode(Role.PLATFORM_TENANT_ID, RoleCode.of(ROLE_CODE))
                .orElseThrow(() -> new AssertionError("平台模板不存在，本用例无法成立"))
                .getId();
    }

    @Test
    @DisplayName("dry-run：报告有副本、与模板不同，但一行都不写")
    void dryRun不写库() {
        long copyId = 造副本并裁到两个点();
        int before = rolePermissionRepository.findByRole(TENANT, copyId).size();

        RoleConsolidationService.ConsolidateResult result = consolidationService.consolidate(
                new ConsolidateRoleCopiesCommand(TENANT, List.of(ROLE_CODE), true, true, 0L));

        assertThat(result.dryRun()).isTrue();
        assertThat(result.roles()).singleElement().satisfies(role -> {
            assertThat(role.hasCopy()).as("应报告「有副本」").isTrue();
            assertThat(role.sameAsTemplate()).as("裁到 2 个点，必然与模板不同").isFalse();
            assertThat(role.removed()).as("dry-run 不能删副本").isFalse();
        });
        assertThat(rolePermissionRepository.findByRole(TENANT, copyId))
                .as("⚠️ dry-run 写了库 —— 那是这个端点最危险的失败方式")
                .hasSize(before);
        assertThat(roleRepository.findOwnedByCode(TENANT, RoleCode.of(ROLE_CODE)))
                .as("副本必须还在").isPresent();
    }

    @Test
    @DisplayName("执行：副本被删、用户改挂模板、**裁剪变成覆盖行**（有效权限不变）")
    void 执行后裁剪不丢() {
        long copyId = 造副本并裁到两个点();
        long templateId = 平台模板角色();
        // 造一条引用副本的授权
        // ⚠️ 必须是真实的用户行：`iam_user_role.user_id` 有外键 `fk_iam_user_role_user`
        long userId = userRepository.save(User.create(
                TENANT,
                Username.of("consolidate-" + System.nanoTime()),
                com.nexora.iam.domain.model.DisplayName.of("合并测试账号"),
                passwordEncoder.encode("Nexora@Test2026"),
                Email.ofNullable(null),
                Phone.ofNullable(null),
                "integration-test")).getId();
        UserRole granted = userRoleRepository.save(UserRole.grant(
                TENANT, userId, copyId, RoleScope.TENANT, TENANT,
                com.nexora.iam.domain.model.DataScopeType.ALL, null, "integration-test"));
        assertThat(granted.id()).isNotNull();

        RoleConsolidationService.ConsolidateResult result = consolidationService.consolidate(
                new ConsolidateRoleCopiesCommand(TENANT, List.of(ROLE_CODE), false, true, 0L));

        assertThat(result.totalRemoved()).as("副本应被删除").isEqualTo(1);
        assertThat(result.totalRepointed()).as("一条授权应被改挂").isEqualTo(1);

        // ① 副本没了
        assertThat(roleRepository.findOwnedByCode(TENANT, RoleCode.of(ROLE_CODE)))
                .as("合并之后本租户不再有自己的副本").isEmpty();
        // ② 用户改挂到模板
        assertThat(userRoleRepository.findByRole(TENANT, copyId)).as("不该再有引用副本的授权").isEmpty();
        assertThat(userRoleRepository.findByRole(TENANT, templateId))
                .as("授权应改挂到平台模板")
                .hasSize(1);
        // ③ ⚠️ 裁剪保住了：模板 id 上的**租户覆盖行**恰好是原来那 2 个点
        assertThat(权限集(TENANT, templateId))
                .as("⚠️ 裁剪丢了 —— 这是本条缺陷最危险的失败方式")
                .containsExactlyInAnyOrder("tenant:view", "iam:user:view");
        // ④ 反向：模板本身没被污染（模板的权限集不该变成租户的裁剪集）
        assertThat(权限集(Role.PLATFORM_TENANT_ID, templateId))
                .as("⚠️ 往模板上写租户行 = 所有租户共享同一份裁剪（越权面）")
                .isNotEqualTo(Set.of("tenant:view", "iam:user:view"))
                .hasSizeGreaterThan(2);
    }

    @Test
    @DisplayName("执行必须二次确认：缺 confirmed → 428，且什么都没动")
    void 缺确认被拒() {
        long copyId = 造副本并裁到两个点();

        assertThatThrownBy(() -> consolidationService.consolidate(
                new ConsolidateRoleCopiesCommand(TENANT, List.of(ROLE_CODE), false, null, 0L)))
                .isInstanceOf(NexoraException.class)
                .hasMessageContaining("二次确认");

        assertThat(roleRepository.findOwnedByCode(TENANT, RoleCode.of(ROLE_CODE)))
                .as("被拒时不能动数据").isPresent();
        assertThat(rolePermissionRepository.findByRole(TENANT, copyId)).hasSize(2);
    }

    @Test
    @DisplayName("没有副本的租户：报告「无副本」，不做任何事（幂等）")
    void 无副本时幂等() {
        RoleConsolidationService.ConsolidateResult result = consolidationService.consolidate(
                new ConsolidateRoleCopiesCommand(TENANT, List.of(ROLE_CODE), false, true, 0L));

        assertThat(result.totalRemoved()).isZero();
        assertThat(result.roles()).singleElement()
                .satisfies(role -> assertThat(role.hasCopy()).isFalse());
        // 模板仍在
        assertThat(roleRepository.findByCode(Role.PLATFORM_TENANT_ID, RoleCode.of(ROLE_CODE)))
                .isPresent();
    }
}
