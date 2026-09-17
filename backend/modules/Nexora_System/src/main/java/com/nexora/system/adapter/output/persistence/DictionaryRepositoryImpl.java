package com.nexora.system.adapter.output.persistence;

import static com.nexora.system.adapter.output.persistence.entity.table.DictionaryItemEntityTableDef.DICTIONARY_ITEM_ENTITY;
import static com.nexora.system.adapter.output.persistence.entity.table.DictionaryTypeEntityTableDef.DICTIONARY_TYPE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.system.adapter.output.persistence.entity.DictionaryItemEntity;
import com.nexora.system.adapter.output.persistence.entity.DictionaryTypeEntity;
import com.nexora.system.adapter.output.persistence.mapper.DictionaryItemMapper;
import com.nexora.system.adapter.output.persistence.mapper.DictionaryTypeMapper;
import com.nexora.system.domain.model.DictionaryCode;
import com.nexora.system.domain.model.DictionaryItem;
import com.nexora.system.domain.model.DictionaryType;
import com.nexora.system.domain.repository.DictionaryRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 字典仓储实现（MyBatis-Flex）。
 *
 * <p>字典类型与字典项是同一聚合的两个部分，因此共用一个实现类、两个 Mapper：
 * 拆成两个仓储会让「删类型连带删项」的事务边界散落到调用方。
 *
 * <p>两级配置：{@code tenant_id = 0} 为平台内置，租户可自定义自己的字典。
 * 所有方法显式带 {@code tenantId}，且刻意不提供「不带租户查全部」的重载。
 */
@Repository
public class DictionaryRepositoryImpl implements DictionaryRepository {

    private final DictionaryTypeMapper dictionaryTypeMapper;
    private final DictionaryItemMapper dictionaryItemMapper;

    /**
     * 构造仓储实现。
     *
     * @param dictionaryTypeMapper 字典类型 Mapper
     * @param dictionaryItemMapper 字典项 Mapper
     */
    public DictionaryRepositoryImpl(
            DictionaryTypeMapper dictionaryTypeMapper, DictionaryItemMapper dictionaryItemMapper) {
        this.dictionaryTypeMapper = dictionaryTypeMapper;
        this.dictionaryItemMapper = dictionaryItemMapper;
    }

    @Override
    public DictionaryType saveType(DictionaryType type) {
        Instant now = Instant.now();
        DictionaryTypeEntity existing = dictionaryTypeMapper.selectOneByQuery(
                byTypeCode(type.tenantId(), type.code().value()));
        if (existing == null) {
            DictionaryTypeEntity entity = new DictionaryTypeEntity();
            entity.setTenantId(type.tenantId());
            entity.setCode(type.code().value());
            applyTo(entity, type);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            dictionaryTypeMapper.insert(entity);
            return toDomain(entity);
        }
        applyTo(existing, type);
        existing.setUpdatedAt(now);
        dictionaryTypeMapper.update(existing, false);
        return toDomain(existing);
    }

    @Override
    public Optional<DictionaryType> findType(long tenantId, DictionaryCode code) {
        DictionaryTypeEntity entity =
                dictionaryTypeMapper.selectOneByQuery(byTypeCode(tenantId, code.value()));
        return Optional.ofNullable(entity).map(DictionaryRepositoryImpl::toDomain);
    }

    @Override
    public Optional<DictionaryType> findTypeById(long tenantId, long typeId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DICTIONARY_TYPE_ENTITY.ID.eq(typeId))
                .and(DICTIONARY_TYPE_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(dictionaryTypeMapper.selectOneByQuery(wrapper))
                .map(DictionaryRepositoryImpl::toDomain);
    }

    @Override
    public List<DictionaryType> findAllTypes(long tenantId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DICTIONARY_TYPE_ENTITY.TENANT_ID.eq(tenantId))
                .orderBy(DICTIONARY_TYPE_ENTITY.CODE.asc());
        return dictionaryTypeMapper.selectListByQuery(wrapper).stream()
                .map(DictionaryRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public void deleteType(long tenantId, long typeId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DICTIONARY_TYPE_ENTITY.ID.eq(typeId))
                .and(DICTIONARY_TYPE_ENTITY.TENANT_ID.eq(tenantId));
        dictionaryTypeMapper.deleteByQuery(wrapper);
    }

    @Override
    public DictionaryItem saveItem(DictionaryItem item) {
        Instant now = Instant.now();
        DictionaryItemEntity existing = item.id() == null ? null : findItemEntity(item.tenantId(), item.id());
        if (existing == null) {
            DictionaryItemEntity entity = new DictionaryItemEntity();
            entity.setTenantId(item.tenantId());
            applyTo(entity, item);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            dictionaryItemMapper.insert(entity);
            return toDomain(entity);
        }
        applyTo(existing, item);
        existing.setUpdatedAt(now);
        dictionaryItemMapper.update(existing, false);
        return toDomain(existing);
    }

    @Override
    public List<DictionaryItem> findItems(long tenantId, long typeId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DICTIONARY_ITEM_ENTITY.TENANT_ID.eq(tenantId))
                .and(DICTIONARY_ITEM_ENTITY.TYPE_ID.eq(typeId))
                .orderBy(DICTIONARY_ITEM_ENTITY.SORT_ORDER.asc(), DICTIONARY_ITEM_ENTITY.CODE.asc());
        return dictionaryItemMapper.selectListByQuery(wrapper).stream()
                .map(DictionaryRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public void deleteItem(long tenantId, long itemId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DICTIONARY_ITEM_ENTITY.ID.eq(itemId))
                .and(DICTIONARY_ITEM_ENTITY.TENANT_ID.eq(tenantId));
        dictionaryItemMapper.deleteByQuery(wrapper);
    }

    private DictionaryItemEntity findItemEntity(long tenantId, long itemId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DICTIONARY_ITEM_ENTITY.ID.eq(itemId))
                .and(DICTIONARY_ITEM_ENTITY.TENANT_ID.eq(tenantId));
        return dictionaryItemMapper.selectOneByQuery(wrapper);
    }

    private static QueryWrapper byTypeCode(long tenantId, String code) {
        return QueryWrapper.create()
                .where(DICTIONARY_TYPE_ENTITY.TENANT_ID.eq(tenantId))
                .and(DICTIONARY_TYPE_ENTITY.CODE.eq(code));
    }

    private static void applyTo(DictionaryTypeEntity entity, DictionaryType type) {
        entity.setName(type.name());
        entity.setDescription(type.description());
        entity.setBuiltIn(type.builtIn());
    }

    private static void applyTo(DictionaryItemEntity entity, DictionaryItem item) {
        entity.setTypeId(item.typeId());
        entity.setCode(item.code());
        entity.setLabel(item.label());
        entity.setValue(item.value());
        entity.setSortOrder(item.sortOrder());
        entity.setEnabled(item.enabled());
    }

    private static DictionaryType toDomain(DictionaryTypeEntity entity) {
        return DictionaryType.of(
                entity.getId(),
                entity.getTenantId(),
                DictionaryCode.of(entity.getCode()),
                entity.getName(),
                entity.getDescription(),
                Boolean.TRUE.equals(entity.getBuiltIn()));
    }

    private static DictionaryItem toDomain(DictionaryItemEntity entity) {
        return DictionaryItem.of(
                entity.getId(),
                entity.getTenantId(),
                entity.getTypeId(),
                entity.getCode(),
                entity.getLabel(),
                entity.getValue(),
                entity.getSortOrder() == null ? 0 : entity.getSortOrder(),
                Boolean.TRUE.equals(entity.getEnabled()));
    }
}
