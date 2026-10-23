package com.nexora.organization.adapter.output.persistence;

import static com.nexora.organization.adapter.output.persistence.entity.table.EmployeeTeamEntityTableDef.EMPLOYEE_TEAM_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.organization.adapter.output.persistence.entity.EmployeeTeamEntity;
import com.nexora.organization.adapter.output.persistence.mapper.EmployeeTeamMapper;
import com.nexora.organization.domain.model.EmployeeTeam;
import com.nexora.organization.domain.repository.EmployeeTeamRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 员工-团队关系仓储实现（MyBatis-Flex）。
 *
 * <p>所有查询强制同时携带 {@code tenantId} 与 {@code organizationId}。
 */
@Repository
public class EmployeeTeamRepositoryImpl implements EmployeeTeamRepository {

    private final EmployeeTeamMapper employeeTeamMapper;

    public EmployeeTeamRepositoryImpl(EmployeeTeamMapper employeeTeamMapper) {
        this.employeeTeamMapper = employeeTeamMapper;
    }

    @Override
    public EmployeeTeam save(EmployeeTeam relation) {
        EmployeeTeamEntity entity = toEntity(relation);
        if (entity.getId() == null) {
            employeeTeamMapper.insert(entity);
            relation.assignId(entity.getId());
        } else {
            employeeTeamMapper.update(entity, false);
        }
        return relation;
    }

    @Override
    public Optional<EmployeeTeam> findByEmployeeAndTeam(
            long tenantId, long organizationId, long employeeId, long teamId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_TEAM_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_TEAM_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(EMPLOYEE_TEAM_ENTITY.EMPLOYEE_ID.eq(employeeId))
                .and(EMPLOYEE_TEAM_ENTITY.TEAM_ID.eq(teamId));
        return Optional.ofNullable(employeeTeamMapper.selectOneByQuery(wrapper))
                .map(EmployeeTeamRepositoryImpl::toDomain);
    }

    @Override
    public List<EmployeeTeam> findByEmployee(long tenantId, long organizationId, long employeeId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_TEAM_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_TEAM_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(EMPLOYEE_TEAM_ENTITY.EMPLOYEE_ID.eq(employeeId))
                .orderBy(EMPLOYEE_TEAM_ENTITY.ID.asc());
        return employeeTeamMapper.selectListByQuery(wrapper).stream()
                .map(EmployeeTeamRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public List<EmployeeTeam> findByTeam(long tenantId, long organizationId, long teamId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_TEAM_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_TEAM_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(EMPLOYEE_TEAM_ENTITY.TEAM_ID.eq(teamId))
                .orderBy(EMPLOYEE_TEAM_ENTITY.ID.asc());
        return employeeTeamMapper.selectListByQuery(wrapper).stream()
                .map(EmployeeTeamRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public long countByTeam(long tenantId, long organizationId, long teamId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_TEAM_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_TEAM_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(EMPLOYEE_TEAM_ENTITY.TEAM_ID.eq(teamId));
        return employeeTeamMapper.selectCountByQuery(wrapper);
    }

    @Override
    public List<Long> findEmployeeIdsByTeam(long tenantId, long organizationId, long teamId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .select(EMPLOYEE_TEAM_ENTITY.EMPLOYEE_ID)
                .where(EMPLOYEE_TEAM_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_TEAM_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(EMPLOYEE_TEAM_ENTITY.TEAM_ID.eq(teamId));
        List<Long> ids = new ArrayList<>();
        for (EmployeeTeamEntity row : employeeTeamMapper.selectListByQuery(wrapper)) {
            ids.add(row.getEmployeeId());
        }
        return ids;
    }

    @Override
    public boolean delete(long tenantId, long organizationId, long employeeId, long teamId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_TEAM_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_TEAM_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(EMPLOYEE_TEAM_ENTITY.EMPLOYEE_ID.eq(employeeId))
                .and(EMPLOYEE_TEAM_ENTITY.TEAM_ID.eq(teamId));
        return employeeTeamMapper.deleteByQuery(wrapper) > 0;
    }

    private static EmployeeTeamEntity toEntity(EmployeeTeam relation) {
        EmployeeTeamEntity entity = new EmployeeTeamEntity();
        entity.setId(relation.getId());
        entity.setTenantId(relation.getTenantId());
        entity.setOrganizationId(relation.getOrganizationId());
        entity.setEmployeeId(relation.getEmployeeId());
        entity.setTeamId(relation.getTeamId());
        entity.setTeamRole(relation.getTeamRole());
        entity.setJoinedAt(relation.getJoinedAt());
        entity.setCreatedAt(relation.getCreatedAt());
        entity.setCreatedBy(relation.getCreatedBy());
        entity.setUpdatedAt(relation.getUpdatedAt());
        entity.setUpdatedBy(relation.getUpdatedBy());
        return entity;
    }

    private static EmployeeTeam toDomain(EmployeeTeamEntity entity) {
        return EmployeeTeam.rehydrate(
                entity.getId(),
                entity.getTenantId(),
                entity.getOrganizationId(),
                entity.getEmployeeId(),
                entity.getTeamId(),
                entity.getTeamRole(),
                entity.getJoinedAt(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
