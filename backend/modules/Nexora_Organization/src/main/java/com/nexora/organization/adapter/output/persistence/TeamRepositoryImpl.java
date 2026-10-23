package com.nexora.organization.adapter.output.persistence;

import static com.nexora.organization.adapter.output.persistence.entity.table.TeamEntityTableDef.TEAM_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.organization.adapter.output.persistence.entity.TeamEntity;
import com.nexora.organization.adapter.output.persistence.mapper.TeamMapper;
import com.nexora.organization.domain.model.Team;
import com.nexora.organization.domain.model.TeamCode;
import com.nexora.organization.domain.model.TeamName;
import com.nexora.organization.domain.model.TeamStatus;
import com.nexora.organization.domain.repository.TeamRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 团队仓储实现（MyBatis-Flex）。
 *
 * <p>所有查询强制同时携带 {@code tenantId} 与 {@code organizationId}。
 */
@Repository
public class TeamRepositoryImpl implements TeamRepository {

    private final TeamMapper teamMapper;

    public TeamRepositoryImpl(TeamMapper teamMapper) {
        this.teamMapper = teamMapper;
    }

    @Override
    public Team save(Team team) {
        TeamEntity entity = toEntity(team);
        if (entity.getId() == null) {
            teamMapper.insert(entity);
            team.assignId(entity.getId());
        } else {
            teamMapper.update(entity, false);
        }
        return team;
    }

    @Override
    public Optional<Team> findById(long tenantId, long organizationId, long teamId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEAM_ENTITY.ID.eq(teamId))
                .and(TEAM_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEAM_ENTITY.ORGANIZATION_ID.eq(organizationId));
        return Optional.ofNullable(teamMapper.selectOneByQuery(wrapper))
                .map(TeamRepositoryImpl::toDomain);
    }

    @Override
    public boolean existsByCode(long tenantId, long organizationId, TeamCode code) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEAM_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEAM_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(TEAM_ENTITY.CODE.eq(code.value()));
        return teamMapper.selectCountByQuery(wrapper) > 0L;
    }

    @Override
    public List<Team> findByOrganization(long tenantId, long organizationId, TeamStatus status) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEAM_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEAM_ENTITY.ORGANIZATION_ID.eq(organizationId));
        if (status != null) {
            wrapper.and(TEAM_ENTITY.STATUS.eq(status.name()));
        }
        wrapper.orderBy(TEAM_ENTITY.CREATED_AT.desc());
        return teamMapper.selectListByQuery(wrapper).stream()
                .map(TeamRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public long countByOrganization(long tenantId, long organizationId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TEAM_ENTITY.TENANT_ID.eq(tenantId))
                .and(TEAM_ENTITY.ORGANIZATION_ID.eq(organizationId));
        return teamMapper.selectCountByQuery(wrapper);
    }

    private static TeamEntity toEntity(Team team) {
        TeamEntity entity = new TeamEntity();
        entity.setId(team.getId());
        entity.setTenantId(team.getTenantId());
        entity.setOrganizationId(team.getOrganizationId());
        entity.setCode(team.getCode().value());
        entity.setName(team.getName().value());
        entity.setDescription(team.getDescription());
        entity.setStatus(team.getStatus().name());
        entity.setCreatedAt(team.getCreatedAt());
        entity.setCreatedBy(team.getCreatedBy());
        entity.setUpdatedAt(team.getUpdatedAt());
        entity.setUpdatedBy(team.getUpdatedBy());
        return entity;
    }

    private static Team toDomain(TeamEntity entity) {
        return Team.rehydrate(
                entity.getId(),
                entity.getTenantId(),
                entity.getOrganizationId(),
                TeamCode.of(entity.getCode()),
                TeamName.of(entity.getName()),
                entity.getDescription(),
                TeamStatus.valueOf(entity.getStatus()),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
