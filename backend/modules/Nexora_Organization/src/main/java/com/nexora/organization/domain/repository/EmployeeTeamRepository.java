package com.nexora.organization.domain.repository;

import com.nexora.organization.domain.model.EmployeeTeam;
import java.util.List;
import java.util.Optional;

/**
 * 员工-团队关系仓储。
 *
 * <p>所有查询强制携带 {@code tenantId} 与 {@code organizationId}，
 * 理由与员工-部门关系一致：员工与团队必须同属一个企业。
 */
public interface EmployeeTeamRepository {

    /**
     * 保存关系（新增或更新）。
     *
     * @param relation 关系聚合
     * @return 保存后的关系，已回填主键
     */
    EmployeeTeam save(EmployeeTeam relation);

    /**
     * 按员工与团队查询关系。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param teamId         团队标识
     * @return 关系，不存在时为空
     */
    Optional<EmployeeTeam> findByEmployeeAndTeam(
            long tenantId, long organizationId, long employeeId, long teamId);

    /**
     * 查询员工在企业内的全部团队归属。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @return 关系列表
     */
    List<EmployeeTeam> findByEmployee(long tenantId, long organizationId, long employeeId);

    /**
     * 查询团队下的全部归属关系。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param teamId         团队标识
     * @return 关系列表
     */
    List<EmployeeTeam> findByTeam(long tenantId, long organizationId, long teamId);

    /**
     * 统计团队下的归属关系数量。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param teamId         团队标识
     * @return 关系数量
     */
    long countByTeam(long tenantId, long organizationId, long teamId);

    /**
     * 查询团队下的员工标识列表。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param teamId         团队标识
     * @return 员工标识列表
     */
    List<Long> findEmployeeIdsByTeam(long tenantId, long organizationId, long teamId);

    /**
     * 删除员工与团队的归属关系。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param teamId         团队标识
     * @return 确实删除了记录返回 {@code true}
     */
    boolean delete(long tenantId, long organizationId, long employeeId, long teamId);
}
