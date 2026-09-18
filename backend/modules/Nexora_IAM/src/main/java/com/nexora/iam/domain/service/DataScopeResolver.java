package com.nexora.iam.domain.service;

import com.nexora.iam.domain.model.DataScope;
import com.nexora.iam.domain.model.DataScopeType;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.model.UserRole;
import com.nexora.iam.domain.repository.UserRoleRepository;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 数据范围解析领域服务。
 *
 * <p>对应 {@code 05-permission-matrix.md} §5 的三级数据范围。职责是把用户在
 * 某租户 + 某企业下的多条分配合并成<strong>一个</strong>范围快照。
 *
 * <p><strong>合并规则：取最宽的范围</strong>。一个用户可能同时拥有
 * 「A 企业全部数据」与「B 企业仅本部门」两条分配，此时他在 A 企业下应能看全部——
 * 若取最窄，多授予一个角色反而缩小了可见范围，与直觉相反。
 *
 * <p>数据范围<strong>不参与</strong> {@code hasPermission} 判定（那是功能权限），
 * 而是由业务模块取到快照后自行拼查询条件——「哪些列是部门列」只有业务模块自己知道
 * （{@code 01-module-design.md} §8.3）。
 */
public class DataScopeResolver {

    private final UserRoleRepository userRoleRepository;
    private final DepartmentSubtreePort departmentSubtreePort;

    public DataScopeResolver(
            UserRoleRepository userRoleRepository, DepartmentSubtreePort departmentSubtreePort) {
        this.userRoleRepository =
                Objects.requireNonNull(userRoleRepository, "用户-角色分配仓储不能为空");
        this.departmentSubtreePort =
                Objects.requireNonNull(departmentSubtreePort, "部门子树查询端口不能为空");
    }

    /**
     * 解析用户在某企业上下文下的数据范围。
     *
     * @param tenantId       租户标识
     * @param userId         用户标识
     * @param organizationId 企业标识，0 表示无企业上下文
     * @return 数据范围快照；无任何生效分配时返回「仅本人」
     */
    public DataScope resolve(long tenantId, long userId, long organizationId) {
        List<UserRole> assignments =
                userRoleRepository.findByUser(tenantId, userId).stream()
                        .filter(assignment -> assignment.effectiveIn(tenantId, organizationId))
                        .toList();
        if (assignments.isEmpty()) {
            // 无分配时给「仅本人」而非「全部」：失败方向必须指向最小可见范围。
            return DataScope.self(userId);
        }

        DataScopeType widest = assignments.stream()
                .map(UserRole::dataScopeType)
                .min(Comparator.comparingInt(Enum::ordinal))
                .orElse(DataScopeType.SELF);

        return switch (widest) {
            case ALL -> DataScope.all();
            // CUSTOM 第一阶段不实现解析（DataScopeType 的决策 D12）。这里折叠为「仅本人」
            // 而不是「全部」——本文件上面刚写过「失败方向必须指向最小可见范围」，
            // 而折叠为 ALL 会让「配置了自定义范围」的角色拿到全租户数据：
            // 越权且静默，配置者从界面上看不出自己给的权限比预期大。
            // 收紧成 SELF 的代价是「该角色看到的数据比预期少」，这是可接受的失败方向。
            case CUSTOM -> DataScope.self(userId);
            case ORGANIZATION -> resolveOrganizationScope(tenantId, assignments);
            case DEPARTMENT -> resolveDepartmentScope(assignments);
            case DEPARTMENT_AND_SUB -> resolveDepartmentAndSubScope(tenantId, assignments);
            case SELF -> DataScope.self(userId);
        };
    }

    // ------------------------------------------------------------ 内部

    private DataScope resolveOrganizationScope(long tenantId, List<UserRole> assignments) {
        Set<Long> organizationIds = new LinkedHashSet<>();
        for (UserRole assignment : assignments) {
            if (assignment.dataScopeType() != DataScopeType.ORGANIZATION) {
                continue;
            }
            if (assignment.scopeType() == RoleScope.ORGANIZATION && assignment.scopeId() > 0L) {
                organizationIds.add(assignment.scopeId());
            }
            if (assignment.dataScopeValue() != null) {
                organizationIds.addAll(DataScope.parseIds(assignment.dataScopeValue()));
            }
        }
        if (organizationIds.isEmpty()) {
            // 租户级角色给了企业范围但没给具体企业：企业上下文本身即是范围。
            return new DataScope(DataScopeType.ORGANIZATION, List.of(), List.of(), null);
        }
        return new DataScope(DataScopeType.ORGANIZATION, List.copyOf(organizationIds), List.of(), null);
    }

    private DataScope resolveDepartmentScope(List<UserRole> assignments) {
        Set<Long> departmentIds = new LinkedHashSet<>();
        for (UserRole assignment : assignments) {
            if (assignment.dataScopeType() == DataScopeType.DEPARTMENT) {
                departmentIds.addAll(DataScope.parseIds(assignment.dataScopeValue()));
            }
        }
        return new DataScope(
                DataScopeType.DEPARTMENT, List.of(), List.copyOf(departmentIds), null);
    }

    private DataScope resolveDepartmentAndSubScope(
            long tenantId, List<UserRole> assignments) {
        Set<Long> departmentIds = new LinkedHashSet<>();
        for (UserRole assignment : assignments) {
            if (assignment.dataScopeType() != DataScopeType.DEPARTMENT_AND_SUB) {
                continue;
            }
            List<Long> roots = DataScope.parseIds(assignment.dataScopeValue());
            if (assignment.scopeType() == RoleScope.ORGANIZATION && assignment.scopeId() > 0L) {
                for (Long root : roots) {
                    departmentIds.addAll(
                            departmentSubtreePort.listSubtreeDepartmentIds(
                                    tenantId, assignment.scopeId(), root));
                }
            } else {
                // 租户级分配无法确定企业，无法做子树展开：返回声明值，
                // 由消费方按 path 前缀自行匹配（{@code 01-module-design.md} §8.3）。
                departmentIds.addAll(roots);
            }
        }
        return new DataScope(
                DataScopeType.DEPARTMENT_AND_SUB, List.of(), List.copyOf(departmentIds), null);
    }
}
