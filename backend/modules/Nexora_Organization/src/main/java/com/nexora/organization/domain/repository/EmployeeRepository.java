package com.nexora.organization.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.organization.domain.model.Employee;
import com.nexora.organization.domain.model.EmployeeNo;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 员工仓储。
 *
 * <p>双层隔离的<strong>刻意例外</strong>只有一个：{@link #findByUserId(long, String)}。
 * 用户账号是租户级身份、可跨企业，因此按账号反查员工天然是租户维度的查询。
 * 它只返回员工档案本身，不返回任何企业内结构数据，且返回结果自带
 * {@code organizationId}，后续写入仍会被双层隔离约束。
 */
public interface EmployeeRepository {

    /**
     * 保存员工（新增或更新）。
     *
     * @param employee 员工聚合
     * @return 保存后的员工，已回填主键
     */
    Employee save(Employee employee);

    /**
     * 按租户、企业与主键查询。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @return 员工，不存在时为空
     */
    Optional<Employee> findById(long tenantId, long organizationId, long employeeId);

    /**
     * 按租户与主键查询（不限定企业）。
     *
     * <p>仅供「已有员工主键、需要反查其所属企业」的场景使用，例如对外 Facade
     * 的 {@code findEmployee(tenantId, employeeId)} 与 {@code isActiveEmployee}。
     * 员工主键全局唯一，因此仍以 {@code tenantId} 为强制过滤条件，
     * 不会跨租户泄露数据。
     *
     * @param tenantId   租户标识
     * @param employeeId 员工标识
     * @return 员工，不存在时为空
     */
    Optional<Employee> findByTenantAndId(long tenantId, long employeeId);

    /**
     * 按租户与主键集合批量查询员工（不限定企业，消除跨模块列表页姓名解析 N+1）。
     *
     * <p>与 {@link #findByTenantAndId(long, long)} 同一边界：强制携带 {@code tenantId}。
     *
     * @param tenantId    租户标识
     * @param employeeIds 员工标识集合，为空时返回空列表
     * @return 员工列表
     */
    List<Employee> findByTenantAndIds(long tenantId, Collection<Long> employeeIds);

    /**
     * 按租户与账号标识查询员工档案。
     *
     * @param tenantId 租户标识
     * @param userId   账号标识
     * @return 员工，不存在时为空
     */
    Optional<Employee> findByUserId(long tenantId, String userId);

    /**
     * 判断工号在租户内是否已被占用。
     *
     * <p>工号唯一性是<strong>租户维度</strong>的（{@code uk_employee_no} 为
     * {@code (tenant_id, employee_no)}）：同一租户下不同企业不可重复，
     * 不同租户可重复。
     *
     * @param tenantId   租户标识
     * @param employeeNo 工号
     * @return 已存在返回 {@code true}
     */
    boolean existsByEmployeeNo(long tenantId, EmployeeNo employeeNo);

    /**
     * 按标识集合批量查询员工，用于批量解析部门负责人姓名等展示场景。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeIds    员工标识集合，为空时返回空列表
     * @return 员工列表
     */
    List<Employee> findByIds(long tenantId, long organizationId, List<Long> employeeIds);

    /**
     * 分页查询企业下的员工。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param query          查询条件
     * @param pageNumber     页码，从 1 开始
     * @param pageSize       每页条数
     * @return 分页结果
     */
    PageSlice<Employee> page(
            long tenantId, long organizationId, EmployeeQuery query, int pageNumber, int pageSize);

    /**
     * 统计企业下的在职员工数。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 在职员工数
     */
    long countActiveByOrganization(long tenantId, long organizationId);
}
