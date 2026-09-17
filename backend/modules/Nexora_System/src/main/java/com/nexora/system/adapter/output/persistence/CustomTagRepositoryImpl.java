package com.nexora.system.adapter.output.persistence;

import static com.nexora.system.adapter.output.persistence.entity.table.CustomTagEntityTableDef.CUSTOM_TAG_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.system.adapter.output.persistence.entity.CustomTagEntity;
import com.nexora.system.adapter.output.persistence.mapper.CustomTagMapper;
import com.nexora.system.domain.model.CustomTag;
import com.nexora.system.domain.repository.CustomTagRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 自定义标签仓储实现（MyBatis-Flex）。
 *
 * <p>纯租户级数据，所有方法显式带 {@code tenantId}。
 * 按 {@code (tenant_id, entity_type, code)} 这个唯一键做「存在即更新、不存在即插入」。
 */
@Repository
public class CustomTagRepositoryImpl implements CustomTagRepository {

    private final CustomTagMapper customTagMapper;

    /**
     * 构造仓储实现。
     *
     * @param customTagMapper 自定义标签 Mapper
     */
    public CustomTagRepositoryImpl(CustomTagMapper customTagMapper) {
        this.customTagMapper = customTagMapper;
    }

    @Override
    public CustomTag save(CustomTag tag) {
        Instant now = Instant.now();
        CustomTagEntity existing = customTagMapper.selectOneByQuery(
                byTagKey(tag.tenantId(), tag.entityType(), tag.code()));
        if (existing == null) {
            CustomTagEntity entity = new CustomTagEntity();
            entity.setTenantId(tag.tenantId());
            entity.setEntityType(tag.entityType());
            entity.setCode(tag.code());
            applyTo(entity, tag);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            customTagMapper.insert(entity);
            return toDomain(entity);
        }
        applyTo(existing, tag);
        existing.setUpdatedAt(now);
        customTagMapper.update(existing, false);
        return toDomain(existing);
    }

    @Override
    public Optional<CustomTag> find(long tenantId, String entityType, String code) {
        CustomTagEntity entity =
                customTagMapper.selectOneByQuery(byTagKey(tenantId, entityType, code));
        return Optional.ofNullable(entity).map(CustomTagRepositoryImpl::toDomain);
    }

    @Override
    public List<CustomTag> findAll(long tenantId, String entityType) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(CUSTOM_TAG_ENTITY.TENANT_ID.eq(tenantId))
                .and(CUSTOM_TAG_ENTITY.ENTITY_TYPE.eq(entityType))
                .orderBy(CUSTOM_TAG_ENTITY.CODE.asc());
        return customTagMapper.selectListByQuery(wrapper).stream()
                .map(CustomTagRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public void delete(long tenantId, long tagId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(CUSTOM_TAG_ENTITY.ID.eq(tagId))
                .and(CUSTOM_TAG_ENTITY.TENANT_ID.eq(tenantId));
        customTagMapper.deleteByQuery(wrapper);
    }

    private static QueryWrapper byTagKey(long tenantId, String entityType, String code) {
        return QueryWrapper.create()
                .where(CUSTOM_TAG_ENTITY.TENANT_ID.eq(tenantId))
                .and(CUSTOM_TAG_ENTITY.ENTITY_TYPE.eq(entityType))
                .and(CUSTOM_TAG_ENTITY.CODE.eq(code));
    }

    private static void applyTo(CustomTagEntity entity, CustomTag tag) {
        entity.setLabel(tag.label());
        entity.setColor(tag.color());
    }

    private static CustomTag toDomain(CustomTagEntity entity) {
        return CustomTag.of(
                entity.getId(),
                entity.getTenantId(),
                entity.getEntityType(),
                entity.getCode(),
                entity.getLabel(),
                entity.getColor());
    }
}
