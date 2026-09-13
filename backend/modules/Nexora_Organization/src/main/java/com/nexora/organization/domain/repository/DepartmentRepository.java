package com.nexora.organization.domain.repository;

import com.nexora.organization.domain.model.Department;
import com.nexora.organization.domain.model.DepartmentCode;
import com.nexora.organization.domain.model.DepartmentPath;
import java.util.List;
import java.util.Optional;

/**
 * 部门仓储。
 *
 * <p><strong>双层隔离</strong>：本模块所有部门查询都必须同时携带
 * {@code tenantId} 与 {@code organizationId}（{@code 01-module-design.md} §6）。
 * 刻意不提供「只按 tenantId 查部门」的方法——接口一旦存在，就一定会有调用方
 * 图省事使用它，而同一租户下 A 企业的部门出现在 B 企业部门树里这类越权
 * 不会报错，只会静默串数据（{@code 05-permission-matrix.md} §5）。
 */
public interface DepartmentRepository {

    /**
     * 保存部门（新增或更新）。
     *
     * @param department 部门聚合
     * @return 保存后的部门，已回填主键
     */
    Department save(Department department);

    /**
     * 按租户、企业与主键查询。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param departmentId   部门标识
     * @return 部门，不存在时为空
     */
    Optional<Department> findById(long tenantId, long organizationId, long departmentId);

    /**
     * 按租户与主键查询（不限定企业）。
     *
     * <p>仅供「已有部门主键、需要反查其所属企业」的场景使用，例如对外 Facade
     * 的 {@code listEmployeeIdsByDepartment(tenantId, departmentId)}。
     * 部门主键全局唯一，因此仍以 {@code tenantId} 为强制过滤条件，
     * 不会跨租户泄露数据；企业维度由主键本身唯一确定。
     *
     * @param tenantId     租户标识
     * @param departmentId 部门标识
     * @return 部门，不存在时为空
     */
    Optional<Department> findByTenantAndId(long tenantId, long departmentId);

    /**
     * 判断编码在企业内是否已被占用。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param code           部门编码
     * @return 已存在返回 {@code true}
     */
    boolean existsByCode(long tenantId, long organizationId, DepartmentCode code);

    /**
     * 查询企业下的全部部门。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 部门列表，按层级与同级排序值排列
     */
    List<Department> findByOrganization(long tenantId, long organizationId);

    /**
     * 按物化路径前缀查询子树，<strong>包含该部门自身</strong>。
     *
     * <p>这是物化路径的核心收益：查子树退化为一次前缀匹配，避免每次递归
     * （{@code 01-module-design.md} §7）。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param pathPrefix     子树根部门的路径，例如 {@code /1/5/}
     * @return 子树内的部门列表（含根）
     */
    List<Department> findSubtree(long tenantId, long organizationId, DepartmentPath pathPrefix);

    /**
     * 查询直接下级部门。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param parentId       上级部门标识，为 {@code null} 时查询根部门
     * @return 直接下级列表
     */
    List<Department> findChildren(long tenantId, long organizationId, Long parentId);

    /**
     * 统计企业下的部门总数。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 部门总数
     */
    long countByOrganization(long tenantId, long organizationId);
}
