package com.nexora.organization.adapter.output.persistence;

import static com.nexora.organization.adapter.output.persistence.entity.table.PositionEntityTableDef.POSITION_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.organization.adapter.output.persistence.entity.PositionEntity;
import com.nexora.organization.adapter.output.persistence.mapper.PositionMapper;
import com.nexora.organization.domain.model.Position;
import com.nexora.organization.domain.model.PositionCode;
import com.nexora.organization.domain.model.PositionName;
import com.nexora.organization.domain.model.PositionStatus;
import com.nexora.organization.domain.repository.PositionRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 岗位仓储实现（MyBatis-Flex）。
 *
 * <p>所有查询强制同时携带 {@code tenantId} 与 {@code organizationId}。
 */
@Repository
public class PositionRepositoryImpl implements PositionRepository {

    private final PositionMapper positionMapper;

    public PositionRepositoryImpl(PositionMapper positionMapper) {
        this.positionMapper = positionMapper;
    }

    @Override
    public Position save(Position position) {
        PositionEntity entity = toEntity(position);
        if (entity.getId() == null) {
            positionMapper.insert(entity);
            position.assignId(entity.getId());
        } else {
            positionMapper.update(entity, false);
        }
        return position;
    }

    @Override
    public Optional<Position> findById(long tenantId, long organizationId, long positionId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(POSITION_ENTITY.ID.eq(positionId))
                .and(POSITION_ENTITY.TENANT_ID.eq(tenantId))
                .and(POSITION_ENTITY.ORGANIZATION_ID.eq(organizationId));
        return Optional.ofNullable(positionMapper.selectOneByQuery(wrapper))
                .map(PositionRepositoryImpl::toDomain);
    }

    @Override
    public boolean existsByCode(long tenantId, long organizationId, PositionCode code) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(POSITION_ENTITY.TENANT_ID.eq(tenantId))
                .and(POSITION_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(POSITION_ENTITY.CODE.eq(code.value()));
        return positionMapper.selectCountByQuery(wrapper) > 0L;
    }

    @Override
    public List<Position> findByOrganization(
            long tenantId, long organizationId, PositionStatus status) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(POSITION_ENTITY.TENANT_ID.eq(tenantId))
                .and(POSITION_ENTITY.ORGANIZATION_ID.eq(organizationId));
        if (status != null) {
            wrapper.and(POSITION_ENTITY.STATUS.eq(status.name()));
        }
        wrapper.orderBy(POSITION_ENTITY.LEVEL.asc()).orderBy(POSITION_ENTITY.CREATED_AT.desc());
        return positionMapper.selectListByQuery(wrapper).stream()
                .map(PositionRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public long countByOrganization(long tenantId, long organizationId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(POSITION_ENTITY.TENANT_ID.eq(tenantId))
                .and(POSITION_ENTITY.ORGANIZATION_ID.eq(organizationId));
        return positionMapper.selectCountByQuery(wrapper);
    }

    private static PositionEntity toEntity(Position position) {
        PositionEntity entity = new PositionEntity();
        entity.setId(position.getId());
        entity.setTenantId(position.getTenantId());
        entity.setOrganizationId(position.getOrganizationId());
        entity.setCode(position.getCode().value());
        entity.setName(position.getName().value());
        entity.setLevel(position.getLevel());
        entity.setDescription(position.getDescription());
        entity.setStatus(position.getStatus().name());
        entity.setCreatedAt(position.getCreatedAt());
        entity.setCreatedBy(position.getCreatedBy());
        entity.setUpdatedAt(position.getUpdatedAt());
        entity.setUpdatedBy(position.getUpdatedBy());
        return entity;
    }

    private static Position toDomain(PositionEntity entity) {
        return Position.rehydrate(
                entity.getId(),
                entity.getTenantId(),
                entity.getOrganizationId(),
                PositionCode.of(entity.getCode()),
                PositionName.of(entity.getName()),
                entity.getLevel(),
                entity.getDescription(),
                PositionStatus.valueOf(entity.getStatus()),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
