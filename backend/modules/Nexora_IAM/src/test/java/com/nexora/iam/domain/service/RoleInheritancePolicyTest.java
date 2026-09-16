package com.nexora.iam.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.RoleName;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.repository.RoleInheritanceRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 角色继承策略测试。
 *
 * <p>对应 {@code 09-test-plan.md} §2.2。**成环必须显式测试**：继承成环不会立即报错，
 * 而是让权限展开陷入死循环或静默返回错误集合——与 M02 部门树成环同类问题，
 * 是本模块最容易出静默错误的地方。
 */
class RoleInheritancePolicyTest {

    private static final long TENANT = 1L;
    private static final String OPERATOR = "tester";

    /** 内存桩：用邻接表保存继承关系。 */
    private static final class StubRepository implements RoleInheritanceRepository {

        private final Map<Long, List<Long>> parents = new HashMap<>();

        @Override
        public void save(long tenantId, long childRoleId, long parentRoleId) {
            parents.computeIfAbsent(childRoleId, key -> new ArrayList<>()).add(parentRoleId);
        }

        @Override
        public List<Long> findParents(long tenantId, long childRoleId) {
            return List.copyOf(parents.getOrDefault(childRoleId, List.of()));
        }

        @Override
        public List<Long> findChildren(long tenantId, long parentRoleId) {
            return parents.entrySet().stream()
                    .filter(entry -> entry.getValue().contains(parentRoleId))
                    .map(Map.Entry::getKey)
                    .toList();
        }

        @Override
        public void delete(long tenantId, long childRoleId, long parentRoleId) {
            parents.getOrDefault(childRoleId, new ArrayList<>()).remove(parentRoleId);
        }
    }

    private StubRepository repository;
    private RoleInheritancePolicy policy;

    @BeforeEach
    void setUp() {
        repository = new StubRepository();
        policy = new RoleInheritancePolicy(repository);
    }

    private static Role role(long id, String code, RoleScope scope) {
        Role role =
                Role.create(
                        TENANT,
                        RoleCode.of(code),
                        RoleName.of("角色" + id),
                        scope,
                        null,
                        OPERATOR);
        role.assignId(id);
        return role;
    }

    @Test
    @DisplayName("正常继承应通过")
    void 正常继承应通过() {
        Role child = role(1L, "PROJECT_LEAD", RoleScope.ORGANIZATION);
        Role parent = role(2L, "ORG_MEMBER", RoleScope.ORGANIZATION);

        policy.assertInheritable(TENANT, child, parent);
    }

    @Test
    @DisplayName("自己继承自己应被拒绝")
    void 自环应被拒绝() {
        Role self = role(1L, "PROJECT_LEAD", RoleScope.ORGANIZATION);

        assertThatThrownBy(() -> policy.assertNoCycle(TENANT, 1L, 1L))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> policy.assertInheritable(TENANT, self, self))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("间接成环应被拒绝（A→B 已存在时，B 不能继承 A）")
    void 间接成环应被拒绝() {
        // A(1) 继承 B(2)
        repository.save(TENANT, 1L, 2L);

        // 再让 B(2) 继承 A(1) 会形成 1→2→1
        assertThatThrownBy(() -> policy.assertNoCycle(TENANT, 2L, 1L))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("多层链上成环应被拒绝（A→B→C 已存在时，C 不能继承 A）")
    void 多层成环应被拒绝() {
        repository.save(TENANT, 1L, 2L);
        repository.save(TENANT, 2L, 3L);

        assertThatThrownBy(() -> policy.assertNoCycle(TENANT, 3L, 1L))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("企业角色继承平台角色应被拒绝（作用域越级）")
    void 作用域越级应被拒绝() {
        Role child = role(1L, "PROJECT_LEAD", RoleScope.ORGANIZATION);
        Role parent = role(2L, "PLATFORM_ADMIN", RoleScope.PLATFORM);

        assertThatThrownBy(() -> policy.assertInheritable(TENANT, child, parent))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("expandAncestors 应展开多层祖先并含自身")
    void 展开祖先() {
        repository.save(TENANT, 1L, 2L);
        repository.save(TENANT, 2L, 3L);

        Set<Long> expanded = policy.expandAncestors(TENANT, List.of(1L));

        assertThat(expanded).containsExactlyInAnyOrder(1L, 2L, 3L);
    }
}
