package com.nexora.iam.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.iam.domain.model.DataScope;
import com.nexora.iam.domain.model.DataScopeType;
import com.nexora.iam.domain.model.OrganizationRoleAssignment;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.model.UserRole;
import com.nexora.iam.domain.repository.UserRoleRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code DataScopeResolver} 的守门人（{@code O-39} —— <b>安全边界零覆盖</b>）。
 *
 * <h2>⚠️⚠️ 这个文件为什么必须存在</h2>
 * <p>{@code CUSTOM} 被折叠成 {@code SELF}（而不是 {@code ALL}）是 O-15 修复的**安全边界**：
 * 「配置了自定义范围」的角色**只能看自己**。
 * 而修复之后**全仓没有任何测试引用它** —— 谁把它改回 {@code DataScope.all()}，
 * 数据范围就会从「只看自己」**静默放大到看全部**，且没有任何测试会拦。
 *
 * <p>⚠️ 本文件的核心用例是 {@link #CUSTOM折叠为SELF而不是ALL()}：
 * 它断言的是「**失败方向指向最小可见范围**」这条不变式。
 *
 * <h2>⚠️ 另一个守卫：枚举顺序就是语义</h2>
 * <p>{@code resolve} 用 {@code min(Comparator.comparingInt(Enum::ordinal))} 取「最宽」——
 * 于是**枚举的声明顺序**决定了谁更宽。有人重排 {@code DataScopeType} 会让「取最宽」
 * 静默反转（多授予一个角色反而缩小可见范围）。→ {@link #枚举顺序必须是从宽到窄()} 钉住它。
 */
@DisplayName("O-39：数据范围解析的安全边界（CUSTOM 折叠为 SELF）")
class DataScopeResolverTest {

    private static final long TENANT = 7_100_001L;
    private static final long USER = 42L;
    private static final long ORGANIZATION = 9L;
    private static final String OPERATOR = "test";

    @Test
    @DisplayName("⚠️⚠️ CUSTOM 折叠为 SELF（不是 ALL）—— 这是 O-39 的守门用例")
    void CUSTOM折叠为SELF而不是ALL() {
        DataScopeResolver resolver = resolverWith(assignment(DataScopeType.CUSTOM, null));

        DataScope scope = resolver.resolve(TENANT, USER, 0L);

        assertThat(scope.type())
                .as("⚠️ CUSTOM 必须折叠为 SELF —— 折叠成 ALL 会让「自定义范围」静默变成「看全部」")
                .isEqualTo(DataScopeType.SELF);
        assertThat(scope.selfUserId()).as("SELF 必须带上本人标识").isEqualTo(USER);
        assertThat(scope.type()).as("⚠️ 明确排除 ALL（这条断言是 O-39 的全部意义）")
                .isNotEqualTo(DataScopeType.ALL);
    }

    @Test
    @DisplayName("⚠️ 无任何生效分配 → SELF（失败方向指向最小可见范围）")
    void 无分配时给SELF() {
        DataScopeResolver resolver = resolverWith();

        DataScope scope = resolver.resolve(TENANT, USER, 0L);

        assertThat(scope.type()).isEqualTo(DataScopeType.SELF);
        assertThat(scope.selfUserId()).isEqualTo(USER);
    }

    @Test
    @DisplayName("⚠️ 六种类型的映射表（逐个钉住，改任何一个都会红）")
    void 六种类型的映射() {
        assertThat(resolveSingle(DataScopeType.ALL, null).type()).isEqualTo(DataScopeType.ALL);
        assertThat(resolveSingle(DataScopeType.SELF, null).type()).isEqualTo(DataScopeType.SELF);
        assertThat(resolveSingle(DataScopeType.CUSTOM, null).type())
                .as("CUSTOM → SELF")
                .isEqualTo(DataScopeType.SELF);
        assertThat(resolveSingle(DataScopeType.DEPARTMENT, "[10,11]").departmentIds())
                .as("DEPARTMENT 按声明值给出部门")
                .containsExactly(10L, 11L);
        assertThat(resolveSingle(DataScopeType.DEPARTMENT_AND_SUB, "[20]").departmentIds())
                .as("租户级分配无法展开子树 → 返回声明值（由消费方按 path 前缀匹配）")
                .containsExactly(20L);
        assertThat(resolveSingle(DataScopeType.ORGANIZATION, "[30]").organizationIds())
                .as("ORGANIZATION 按声明值给出企业")
                .containsExactly(30L);
    }

    @Test
    @DisplayName("⚠️ 合并取最宽：SELF + ALL → ALL（多授予一个角色不能缩小可见范围）")
    void 合并取最宽() {
        DataScopeResolver resolver = resolverWith(
                assignment(DataScopeType.SELF, null),
                assignment(DataScopeType.ALL, null));

        assertThat(resolver.resolve(TENANT, USER, 0L).type()).isEqualTo(DataScopeType.ALL);
    }

    @Test
    @DisplayName("⚠️ CUSTOM 与其他范围并存时，更宽的那个生效（CUSTOM 被忽略，而不是把整体拉窄）")
    void CUSTOM不拉窄其他范围() {
        DataScopeResolver resolver = resolverWith(
                assignment(DataScopeType.CUSTOM, null),
                assignment(DataScopeType.DEPARTMENT, "[10]"));

        DataScope scope = resolver.resolve(TENANT, USER, 0L);
        assertThat(scope.type())
                .as("⚠️ 若 CUSTOM 被当成「最宽」，用户会因为多了一个自定义角色而看到全租户数据")
                .isEqualTo(DataScopeType.DEPARTMENT);
        assertThat(scope.departmentIds()).containsExactly(10L);
    }

    @Test
    @DisplayName("⚠️ 企业级分配在没有企业上下文（organizationId=0）时不生效")
    void 企业级分配需要企业上下文() {
        UserRole orgAssignment = UserRole.grant(
                TENANT, USER, 1L, RoleScope.ORGANIZATION, ORGANIZATION,
                DataScopeType.ALL, null, OPERATOR);
        DataScopeResolver resolver = resolverWith(orgAssignment);

        assertThat(resolver.resolve(TENANT, USER, 0L).type())
                .as("⚠️ 没有企业上下文时把企业级权限算进来 = 静默越权（UserRole#effectiveIn 的注释）")
                .isEqualTo(DataScopeType.SELF);
        assertThat(resolver.resolve(TENANT, USER, ORGANIZATION).type())
                .as("带上企业上下文后生效")
                .isEqualTo(DataScopeType.ALL);
    }

    @Test
    @DisplayName("⚠️ 企业级 DEPARTMENT_AND_SUB 走端口展开子树")
    void 企业级部门子树展开() {
        UserRole orgAssignment = UserRole.grant(
                TENANT, USER, 1L, RoleScope.ORGANIZATION, ORGANIZATION,
                DataScopeType.DEPARTMENT_AND_SUB, "[20]", OPERATOR);
        DataScopeResolver resolver = new DataScopeResolver(
                new StubUserRoleRepository(List.of(orgAssignment)),
                (tenantId, organizationId, departmentId) -> List.of(departmentId, departmentId + 1));

        DataScope scope = resolver.resolve(TENANT, USER, ORGANIZATION);

        assertThat(scope.type()).isEqualTo(DataScopeType.DEPARTMENT_AND_SUB);
        assertThat(scope.departmentIds())
                .as("子树 = 根 + 子（由 DepartmentSubtreePort 提供）")
                .containsExactly(20L, 21L);
    }

    @Test
    @DisplayName("⚠️ 枚举顺序必须是从宽到窄 —— min(ordinal) 的语义依赖它")
    void 枚举顺序必须是从宽到窄() {
        // ⚠️ 这条不是「洁癖」：`resolve` 用 min(ordinal) 取最宽，
        //    重排枚举会让「取最宽」静默反转（多授予一个角色反而缩小可见范围）。
        assertThat(DataScopeType.values())
                .as("从宽到窄：ALL > ORGANIZATION > DEPARTMENT_AND_SUB > DEPARTMENT > SELF > CUSTOM")
                .containsExactly(
                        DataScopeType.ALL,
                        DataScopeType.ORGANIZATION,
                        DataScopeType.DEPARTMENT_AND_SUB,
                        DataScopeType.DEPARTMENT,
                        DataScopeType.SELF,
                        DataScopeType.CUSTOM);
    }

    // ── 夹具 ────────────────────────────────────────────────────────────

    private static DataScope resolveSingle(DataScopeType type, String value) {
        return resolverWith(assignment(type, value)).resolve(TENANT, USER, 0L);
    }

    private static DataScopeResolver resolverWith(UserRole... assignments) {
        return new DataScopeResolver(
                new StubUserRoleRepository(List.of(assignments)),
                (tenantId, organizationId, departmentId) -> List.of(departmentId));
    }

    private static UserRole assignment(DataScopeType type, String value) {
        return UserRole.grant(TENANT, USER, 1L, RoleScope.TENANT, TENANT, type, value, OPERATOR);
    }

    /** 只实现 {@code findByUser} 的桩（其余方法调用即失败，避免误用）。 */
    private static final class StubUserRoleRepository implements UserRoleRepository {

        private final List<UserRole> assignments;

        private StubUserRoleRepository(Collection<UserRole> assignments) {
            this.assignments = new ArrayList<>(assignments);
        }

        @Override
        public List<UserRole> findByRole(long tenantId, long roleId) {
            // ⚠️ 接口新增方法必须同步补桩 —— 否则**编译期**就红（这是好事：
            //    接口加方法时，所有实现都会被提醒「还有一处没跟上」）
            throw new UnsupportedOperationException();
        }

        @Override
        public int updateRoleId(long tenantId, long id, long newRoleId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<UserRole> findByUser(long tenantId, long userId) {
            return assignments;
        }

        @Override
        public UserRole save(UserRole userRole) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<UserRole> findById(long tenantId, long id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<OrganizationRoleAssignment> findByOrganization(long tenantId, long organizationId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<UserRole> findByUserAndScope(
                long tenantId, long userId, RoleScope scope, long scopeId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean existsByUserAndRole(long tenantId, long userId, long roleId, long scopeId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long countByRole(long tenantId, long roleId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void delete(long tenantId, long id) {
            throw new UnsupportedOperationException();
        }
    }
}
