package com.nexora.iam.testsupport;

import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.repository.RoleRepository;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 有状态的角色仓储桩：<b>把「可见的」与「自己拥有的」分开实现</b>。
 *
 * <h2>⚠️ 为什么必须是一份共享实现</h2>
 * <p>这个区分是 O-68 的全部内容。若每个用例各写一份桩，就可能出现
 * 「A 用例的桩把两者写成同义（于是缺陷仍在也绿）、B 用例的桩写对了」——
 * 前者给出虚假的安心。放在这里，语义只有一处定义。
 *
 * <h2>语义（与生产实现 {@code RoleRepositoryImpl} 一致）</h2>
 * <ul>
 *   <li>{@link #findByCode} —— 本租户优先，其次平台模板（{@code tenant_id = 0}）；</li>
 *   <li>{@link #findOwnedByCode} —— 只看本租户，<b>不回退</b>。</li>
 * </ul>
 *
 * <p>⚠️ 若把两者写成同一份逻辑，{@code BuiltInRoleProvisionerIsolationTest} 与
 * {@code TenantProvisioningServiceOwnerBindingTest} 都会在缺陷仍在时变绿。
 */
public final class FallbackRoleRepository implements RoleRepository {

    private final Map<Long, Map<String, Role>> byTenant = new HashMap<>();
    private long nextId = 1;

    /** 平台模板数量（{@code tenant_id = 0}）。 */
    public int templateCount() {
        return byTenant.getOrDefault(Role.PLATFORM_TENANT_ID, Map.of()).size();
    }

    /** 某租户<b>自己拥有</b>的角色数量（不含平台模板）。 */
    public int ownedCount(long tenantId) {
        return byTenant.getOrDefault(tenantId, Map.of()).size();
    }

    @Override
    public Role save(Role role) {
        if (role.getId() == null) {
            role.assignId(nextId++);
        }
        byTenant
                .computeIfAbsent(role.getTenantId(), key -> new LinkedHashMap<>())
                .put(role.getCode().value(), role);
        return role;
    }

    @Override
    public Optional<Role> findById(long tenantId, long roleId) {
        return visible(tenantId).values().stream()
                .filter(role -> role.getId() != null && role.getId() == roleId)
                .findFirst();
    }

    @Override
    public Optional<Role> findOwnedById(long tenantId, long roleId) {
        return findById(tenantId, roleId).filter(role -> role.getTenantId() == tenantId);
    }

    @Override
    public Optional<Role> findByCode(long tenantId, RoleCode code) {
        // ⚠️ 回退语义：本租户优先，其次平台模板 —— 这是 O-68 的触发条件本身
        Optional<Role> own = findOwnedByCode(tenantId, code);
        if (own.isPresent()) {
            return own;
        }
        return findOwnedByCode(Role.PLATFORM_TENANT_ID, code);
    }

    @Override
    public Optional<Role> findOwnedByCode(long tenantId, RoleCode code) {
        return Optional.ofNullable(byTenant.getOrDefault(tenantId, Map.of()).get(code.value()));
    }

    @Override
    public boolean existsByCode(long tenantId, RoleCode code) {
        return findByCode(tenantId, code).isPresent();
    }

    @Override
    public List<Role> findAll(long tenantId, RoleScope scope) {
        return visible(tenantId).values().stream()
                .filter(role -> scope == null || role.getScope() == scope)
                .toList();
    }

    @Override
    public List<Role> findByIds(long tenantId, Collection<Long> roleIds) {
        return visible(tenantId).values().stream()
                .filter(role -> role.getId() != null && roleIds.contains(role.getId()))
                .toList();
    }

    @Override
    public void delete(long tenantId, long roleId) {
        byTenant.getOrDefault(tenantId, new LinkedHashMap<>())
                .values()
                .removeIf(role -> role.getId() != null && role.getId() == roleId);
    }

    private Map<String, Role> visible(long tenantId) {
        Map<String, Role> merged =
                new LinkedHashMap<>(byTenant.getOrDefault(Role.PLATFORM_TENANT_ID, Map.of()));
        merged.putAll(byTenant.getOrDefault(tenantId, Map.of()));
        return merged;
    }
}
