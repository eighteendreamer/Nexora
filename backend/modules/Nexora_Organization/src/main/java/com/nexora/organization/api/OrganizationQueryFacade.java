package com.nexora.organization.api;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 企业组织查询门面，供其它模块依赖。
 *
 * <p>这是 Nexora_Organization 对外暴露的查询能力边界。其它模块<strong>只能</strong>
 * 依赖本包（{@code com.nexora.organization.api}），不得引用 domain / application /
 * adapter 下的任何类型——该约束由架构测试强制。
 *
 * <p>本门面只提供读取能力。企业的写操作不对外开放，必须经 HTTP 接口并受权限管控。
 *
 * <p><strong>签名设计</strong>：除按令牌 / 按主键反查这类「标识本身已唯一确定
 * 企业」的场景外，所有方法都要求同时传入 {@code tenantId} 与
 * {@code organizationId}，使双层隔离在接口上可见（{@code 01-module-design.md} §6）。
 */
public interface OrganizationQueryFacade {

    /**
     * 按标识查询企业快照。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 企业快照，不存在或不属于该租户时为空
     */
    Optional<OrganizationSnapshot> findOrganization(long tenantId, long organizationId);

    /**
     * 按员工主键查询员工快照。
     *
     * <p>不带 {@code organizationId}：员工主键全局唯一，且调用方（如 M03 IAM）
     * 通常只持有员工标识，要求它先查出企业标识会迫使它依赖本模块的更多接口。
     * 仍强制 {@code tenantId} 作为租户隔离的硬边界。
     *
     * @param tenantId   租户标识
     * @param employeeId 员工标识
     * @return 员工快照，不存在或不属于该租户时为空
     */
    Optional<EmployeeSnapshot> findEmployee(long tenantId, long employeeId);

    /**
     * 按账号标识查询员工快照。
     *
     * <p>账号是租户级身份、可跨企业，因此该查询天然是租户维度。
     *
     * @param tenantId 租户标识
     * @param userId   账号标识
     * @return 员工快照，不存在时为空
     */
    Optional<EmployeeSnapshot> findEmployeeByUserId(long tenantId, String userId);

    /**
     * 按部门主键查询部门快照。
     *
     * <p>不带 {@code organizationId}：部门主键全局唯一，且调用方通常<strong>只持有部门标识</strong>
     * （例如权限的数据范围里存的是部门 id）。若强制要求先给出企业标识，
     * 调用方就得为了拿路径而先反查企业——而它恰恰没有这个信息，
     * 结果只能退化成「按 id 段做中缀匹配」，用不上本模块已经建好的路径索引。
     * 仍强制 {@code tenantId} 作为租户隔离的硬边界（与
     * {@link #listEmployeeIdsByDepartment} 同一取舍）。
     *
     * <p>返回的快照带 {@code path}（物化路径，形如 {@code /1/5/}），
     * 调用方据此做「某部门及其子树」的前缀匹配，不必为每个对象回查本模块。
     *
     * @param tenantId     租户标识
     * @param departmentId 部门标识
     * @return 部门快照，不存在或不属于该租户时为空
     */
    Optional<DepartmentSnapshot> findDepartment(long tenantId, long departmentId);

    /**
     * 查询企业下的全部部门快照。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 部门快照列表，按层级与同级排序值排列
     */
    List<DepartmentSnapshot> listDepartments(long tenantId, long organizationId);

    /**
     * 查询指定部门的子树快照（<strong>含该部门自身</strong>）。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param departmentId   子树根部门标识
     * @return 子树内的部门快照列表，部门不存在时为空列表
     */
    List<DepartmentSnapshot> listSubtree(long tenantId, long organizationId, long departmentId);

    /**
     * 查询部门下的员工标识列表。
     *
     * <p>不带 {@code organizationId}：部门主键全局唯一，已确定所属企业。
     * 仍强制 {@code tenantId} 作为租户隔离的硬边界。
     *
     * @param tenantId     租户标识
     * @param departmentId 部门标识
     * @return 员工标识列表，部门不存在时为空列表
     */
    List<Long> listEmployeeIdsByDepartment(long tenantId, long departmentId);

    /**
     * 判断员工当前是否在职。
     *
     * <p>供其它模块在放行请求前做快速校验。
     *
     * @param tenantId   租户标识
     * @param employeeId 员工标识
     * @return 在职返回 {@code true}；不存在时返回 {@code false}
     */
    boolean isActiveEmployee(long tenantId, long employeeId);

    /**
     * 按标识集合批量解析企业名称（消除跨模块列表页 N+1，不含跨租户记录）。
     *
     * @param tenantId        租户标识
     * @param organizationIds 企业标识集合，为空时返回空映射
     * @return 企业标识 → 企业名称
     */
    default Map<Long, String> findOrganizationNamesByIds(
            long tenantId, Collection<Long> organizationIds) {
        if (organizationIds == null || organizationIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> result = new LinkedHashMap<>();
        for (Long id : organizationIds) {
            if (id != null && !result.containsKey(id)) {
                findOrganization(tenantId, id).ifPresent(org -> result.put(id, org.name()));
            }
        }
        return result;
    }

    /**
     * 按标识集合批量解析员工姓名（消除跨模块列表页 N+1，不附带部门路径查询）。
     *
     * @param tenantId    租户标识
     * @param employeeIds 员工标识集合，为空时返回空映射
     * @return 员工标识 → 员工姓名
     */
    default Map<Long, String> findEmployeeNamesByIds(
            long tenantId, Collection<Long> employeeIds) {
        if (employeeIds == null || employeeIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> result = new LinkedHashMap<>();
        for (Long id : employeeIds) {
            if (id != null && !result.containsKey(id)) {
                findEmployee(tenantId, id).ifPresent(emp -> result.put(id, emp.name()));
            }
        }
        return result;
    }
}
