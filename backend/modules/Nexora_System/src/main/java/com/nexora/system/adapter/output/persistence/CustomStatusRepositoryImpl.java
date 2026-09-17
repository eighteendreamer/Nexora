package com.nexora.system.adapter.output.persistence;

import static com.nexora.system.adapter.output.persistence.entity.table.CustomStatusEntityTableDef.CUSTOM_STATUS_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.system.adapter.output.persistence.entity.CustomStatusEntity;
import com.nexora.system.adapter.output.persistence.mapper.CustomStatusMapper;
import com.nexora.system.domain.model.CustomStatus;
import com.nexora.system.domain.repository.CustomStatusRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 自定义状态仓储实现（MyBatis-Flex）。
 *
 * <p>纯租户级数据，所有方法显式带 {@code tenantId}。
 * 按 {@code (tenant_id, entity_type, code)} 这个唯一键做「存在即更新、不存在即插入」，
 * 使「同名状态改展示名 / 改颜色」是幂等的覆盖而非新增一条。
 */
@Repository
public class CustomStatusRepositoryImpl implements CustomStatusRepository {

    private final CustomStatusMapper customStatusMapper;

    /**
     * 构造仓储实现。
     *
     * @param customStatusMapper 自定义状态 Mapper
     */
    public CustomStatusRepositoryImpl(CustomStatusMapper customStatusMapper) {
        this.customStatusMapper = customStatusMapper;
    }

    @Override
    public CustomStatus save(CustomStatus status) {
        Instant now = Instant.now();
        CustomStatusEntity existing = customStatusMapper.selectOneByQuery(
                byStatusKey(status.tenantId(), status.entityType(), status.code()));
        if (existing == null) {
            CustomStatusEntity entity = new CustomStatusEntity();
            entity.setTenantId(status.tenantId());
            entity.setEntityType(status.entityType());
            entity.setCode(status.code());
            applyTo(entity, status);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            customStatusMapper.insert(entity);
            return toDomain(entity);
        }
        applyTo(existing, status);
        existing.setUpdatedAt(now);
        customStatusMapper.update(existing, false);
        return toDomain(existing);
    }

    @Override
    public Optional<CustomStatus> find(long tenantId, String entityType, String code) {
        CustomStatusEntity entity =
                customStatusMapper.selectOneByQuery(byStatusKey(tenantId, entityType, code));
        return Optional.ofNullable(entity).map(CustomStatusRepositoryImpl::toDomain);
    }

    @Override
    public List<CustomStatus> findAll(long tenantId, String entityType) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(CUSTOM_STATUS_ENTITY.TENANT_ID.eq(tenantId))
                .and(CUSTOM_STATUS_ENTITY.ENTITY_TYPE.eq(entityType))
                .orderBy(CUSTOM_STATUS_ENTITY.SORT_ORDER.asc(), CUSTOM_STATUS_ENTITY.CODE.asc());
        return customStatusMapper.selectListByQuery(wrapper).stream()
                .map(CustomStatusRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public void delete(long tenantId, long statusId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(CUSTOM_STATUS_ENTITY.ID.eq(statusId))
                .and(CUSTOM_STATUS_ENTITY.TENANT_ID.eq(tenantId));
        customStatusMapper.deleteByQuery(wrapper);
    }

    private static QueryWrapper byStatusKey(long tenantId, String entityType, String code) {
        return QueryWrapper.create()
                .where(CUSTOM_STATUS_ENTITY.TENANT_ID.eq(tenantId))
                .and(CUSTOM_STATUS_ENTITY.ENTITY_TYPE.eq(entityType))
                .and(CUSTOM_STATUS_ENTITY.CODE.eq(code));
    }

    private static void applyTo(CustomStatusEntity entity, CustomStatus status) {
        entity.setLabel(status.label());
        entity.setColor(status.color());
        entity.setIsInitial(status.initial());
        entity.setIsFinal(status.finalState());
        entity.setSortOrder(status.sortOrder());
    }

    private static CustomStatus toDomain(CustomStatusEntity entity) {
        return CustomStatus.of(
                entity.getId(),
                entity.getTenantId(),
                entity.getEntityType(),
                entity.getCode(),
                entity.getLabel(),
                entity.getColor(),
                Boolean.TRUE.equals(entity.getIsInitial()),
                Boolean.TRUE.equals(entity.getIsFinal()),
                entity.getSortOrder() == null ? 0 : entity.getSortOrder());
    }
}
