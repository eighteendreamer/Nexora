package com.nexora.organization.domain.repository;

import com.nexora.organization.domain.model.EmployeeDepartment;
import java.util.List;
import java.util.Optional;

/**
 * 员工-部门关系仓储。
 *
 * <p>所有查询强制携带 {@code tenantId} 与 {@code organizationId}。
 * 关系表额外带企业维度并非冗余：员工与部门必须同属一个企业，
 * 只按 {@code tenantId} 查询会把跨企业的归属关系混在一起。
 */
public interface EmployeeDepartmentRepository {

    /**
     * 保存关系（新增或更新）。
     *
     * @param relation 关系聚合
     * @return 保存后的关系，已回填主键
     */
    EmployeeDepartment save(EmployeeDepartment relation);

    /**
     * 按员工与部门查询关系。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param departmentId   部门标识
     * @return 关系，不存在时为空
     */
    Optional<EmployeeDepartment> findByEmployeeAndDepartment(
            long tenantId, long organizationId, long employeeId, long departmentId);

    /**
     * 查询员工在企业内的全部部门归属。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @return 关系列表，主部门排在首位
     */
    List<EmployeeDepartment> findByEmployee(
            long tenantId, long organizationId, long employeeId);

    /**
     * 查询员工的主部门关系。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @return 主部门关系，未设置主部门时为空
     */
    Optional<EmployeeDepartment> findPrimaryByEmployee(
            long tenantId, long organizationId, long employeeId);

    /**
     * 查询部门下的全部归属关系。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param departmentId   部门标识
     * @return 关系列表
     */
    List<EmployeeDepartment> findByDepartment(
            long tenantId, long organizationId, long departmentId);

    /**
     * 统计部门下的归属关系数量。
     *
     * <p>用于停用部门前判断「部门下是否仍有员工」。刻意统计关系而非在职员工：
     * 离职员工的关系记录按设计保留（设计决策 D7），因此需要由调用方决定
     * 是否把离职关系计入占用。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param departmentId   部门标识
     * @return 关系数量
     */
    long countByDepartment(long tenantId, long organizationId, long departmentId);

    /**
     * 查询部门下的员工标识列表。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param departmentId   部门标识
     * @return 员工标识列表
     */
    List<Long> findEmployeeIdsByDepartment(long tenantId, long organizationId, long departmentId);

    /**
     * 删除员工与部门的归属关系。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param departmentId   部门标识
     * @return 确实删除了记录返回 {@code true}
     */
    boolean delete(long tenantId, long organizationId, long employeeId, long departmentId);
}
