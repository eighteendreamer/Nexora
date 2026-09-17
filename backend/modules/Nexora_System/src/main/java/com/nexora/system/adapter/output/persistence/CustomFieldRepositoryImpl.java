package com.nexora.system.adapter.output.persistence;

import static com.nexora.system.adapter.output.persistence.entity.table.CustomFieldDefinitionEntityTableDef.CUSTOM_FIELD_DEFINITION_ENTITY;
import static com.nexora.system.adapter.output.persistence.entity.table.CustomFieldValueEntityTableDef.CUSTOM_FIELD_VALUE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.system.adapter.output.persistence.entity.CustomFieldDefinitionEntity;
import com.nexora.system.adapter.output.persistence.entity.CustomFieldValueEntity;
import com.nexora.system.adapter.output.persistence.mapper.CustomFieldDefinitionMapper;
import com.nexora.system.adapter.output.persistence.mapper.CustomFieldValueMapper;
import com.nexora.system.domain.model.CustomFieldCode;
import com.nexora.system.domain.model.CustomFieldDefinition;
import com.nexora.system.domain.model.CustomFieldValue;
import com.nexora.system.domain.model.FieldType;
import com.nexora.system.domain.repository.CustomFieldRepository;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 自定义字段仓储实现（MyBatis-Flex）。
 *
 * <p>定义与取值共用一个实现类：{@link #replaceValues} 需要在同一事务里先删后插，
 * 拆成两个仓储会把这段一致性要求推给调用方。
 *
 * <p><strong>取值整体替换</strong>：{@code replaceValues} 先按
 * {@code (tenant_id, entity_type, entity_id)} 删除旧值再写入新值——按字段逐个 upsert
 * 无法表达「这次没提交的字段应当被清空」，会让界面上删掉的取值残留在库里。
 */
@Repository
public class CustomFieldRepositoryImpl implements CustomFieldRepository {

    private final CustomFieldDefinitionMapper customFieldDefinitionMapper;
    private final CustomFieldValueMapper customFieldValueMapper;

    /**
     * 构造仓储实现。
     *
     * @param customFieldDefinitionMapper 字段定义 Mapper
     * @param customFieldValueMapper      字段取值 Mapper
     */
    public CustomFieldRepositoryImpl(
            CustomFieldDefinitionMapper customFieldDefinitionMapper,
            CustomFieldValueMapper customFieldValueMapper) {
        this.customFieldDefinitionMapper = customFieldDefinitionMapper;
        this.customFieldValueMapper = customFieldValueMapper;
    }

    @Override
    public CustomFieldDefinition saveDefinition(CustomFieldDefinition definition) {
        Instant now = Instant.now();
        CustomFieldDefinitionEntity existing = customFieldDefinitionMapper.selectOneByQuery(
                byDefinitionKey(definition.tenantId(), definition.entityType(), definition.code()));
        if (existing == null) {
            CustomFieldDefinitionEntity entity = new CustomFieldDefinitionEntity();
            entity.setTenantId(definition.tenantId());
            entity.setEntityType(definition.entityType());
            entity.setCode(definition.code().value());
            applyTo(entity, definition);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            customFieldDefinitionMapper.insert(entity);
            return toDomain(entity);
        }
        applyTo(existing, definition);
        existing.setUpdatedAt(now);
        customFieldDefinitionMapper.update(existing, false);
        return toDomain(existing);
    }

    @Override
    public Optional<CustomFieldDefinition> findDefinition(long tenantId, long fieldId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(CUSTOM_FIELD_DEFINITION_ENTITY.ID.eq(fieldId))
                .and(CUSTOM_FIELD_DEFINITION_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(customFieldDefinitionMapper.selectOneByQuery(wrapper))
                .map(CustomFieldRepositoryImpl::toDomain);
    }

    @Override
    public Optional<CustomFieldDefinition> findDefinition(
            long tenantId, String entityType, CustomFieldCode code) {
        CustomFieldDefinitionEntity entity = customFieldDefinitionMapper.selectOneByQuery(
                byDefinitionKey(tenantId, entityType, code));
        return Optional.ofNullable(entity).map(CustomFieldRepositoryImpl::toDomain);
    }

    @Override
    public List<CustomFieldDefinition> findDefinitions(long tenantId, String entityType) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(CUSTOM_FIELD_DEFINITION_ENTITY.TENANT_ID.eq(tenantId))
                .and(CUSTOM_FIELD_DEFINITION_ENTITY.ENTITY_TYPE.eq(entityType))
                .orderBy(
                        CUSTOM_FIELD_DEFINITION_ENTITY.SORT_ORDER.asc(),
                        CUSTOM_FIELD_DEFINITION_ENTITY.CODE.asc());
        return customFieldDefinitionMapper.selectListByQuery(wrapper).stream()
                .map(CustomFieldRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public void deleteDefinition(long tenantId, long fieldId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(CUSTOM_FIELD_DEFINITION_ENTITY.ID.eq(fieldId))
                .and(CUSTOM_FIELD_DEFINITION_ENTITY.TENANT_ID.eq(tenantId));
        customFieldDefinitionMapper.deleteByQuery(wrapper);
    }

    @Override
    public long countValues(long tenantId, long fieldId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(CUSTOM_FIELD_VALUE_ENTITY.TENANT_ID.eq(tenantId))
                .and(CUSTOM_FIELD_VALUE_ENTITY.FIELD_ID.eq(fieldId));
        return customFieldValueMapper.selectCountByQuery(wrapper);
    }

    @Override
    public void replaceValues(
            long tenantId, String entityType, long entityId, Map<Long, String> values) {
        customFieldValueMapper.deleteByQuery(byValuesKey(tenantId, entityType, entityId));
        if (values == null || values.isEmpty()) {
            return;
        }
        Instant now = Instant.now();
        values.forEach(
                (fieldId, fieldValue) -> {
                    CustomFieldValueEntity entity = new CustomFieldValueEntity();
                    entity.setTenantId(tenantId);
                    entity.setEntityType(entityType);
                    entity.setEntityId(entityId);
                    entity.setFieldId(fieldId);
                    entity.setFieldValue(fieldValue);
                    entity.setCreatedAt(now);
                    entity.setUpdatedAt(now);
                    customFieldValueMapper.insert(entity);
                });
    }

    @Override
    public Map<Long, String> findValues(long tenantId, String entityType, long entityId) {
        List<CustomFieldValueEntity> entities = customFieldValueMapper.selectListByQuery(
                byValuesKey(tenantId, entityType, entityId));
        Map<Long, String> values = new LinkedHashMap<>();
        for (CustomFieldValueEntity entity : entities) {
            values.put(entity.getFieldId(), entity.getFieldValue());
        }
        return values;
    }

    @Override
    public CustomFieldValue saveValue(CustomFieldValue value) {
        Instant now = Instant.now();
        CustomFieldValueEntity existing = value.id() == null
                ? null
                : customFieldValueMapper.selectOneByQuery(QueryWrapper.create()
                        .where(CUSTOM_FIELD_VALUE_ENTITY.ID.eq(value.id()))
                        .and(CUSTOM_FIELD_VALUE_ENTITY.TENANT_ID.eq(value.tenantId())));
        if (existing == null) {
            CustomFieldValueEntity entity = new CustomFieldValueEntity();
            entity.setTenantId(value.tenantId());
            applyTo(entity, value);
            entity.setCreatedAt(now);
            entity.setUpdatedAt(now);
            customFieldValueMapper.insert(entity);
            return toDomain(entity);
        }
        applyTo(existing, value);
        existing.setUpdatedAt(now);
        customFieldValueMapper.update(existing, false);
        return toDomain(existing);
    }

    private static QueryWrapper byDefinitionKey(
            long tenantId, String entityType, CustomFieldCode code) {
        return byDefinitionKey(tenantId, entityType, code.value());
    }

    private static QueryWrapper byDefinitionKey(long tenantId, String entityType, String code) {
        return QueryWrapper.create()
                .where(CUSTOM_FIELD_DEFINITION_ENTITY.TENANT_ID.eq(tenantId))
                .and(CUSTOM_FIELD_DEFINITION_ENTITY.ENTITY_TYPE.eq(entityType))
                .and(CUSTOM_FIELD_DEFINITION_ENTITY.CODE.eq(code));
    }

    private static QueryWrapper byValuesKey(long tenantId, String entityType, long entityId) {
        return QueryWrapper.create()
                .where(CUSTOM_FIELD_VALUE_ENTITY.TENANT_ID.eq(tenantId))
                .and(CUSTOM_FIELD_VALUE_ENTITY.ENTITY_TYPE.eq(entityType))
                .and(CUSTOM_FIELD_VALUE_ENTITY.ENTITY_ID.eq(entityId));
    }

    private static void applyTo(
            CustomFieldDefinitionEntity entity, CustomFieldDefinition definition) {
        entity.setLabel(definition.label());
        entity.setFieldType(definition.fieldType().externalName());
        entity.setRequired(definition.required());
        entity.setDefaultValue(definition.defaultValue());
        entity.setOptions(definition.options());
        entity.setValidation(definition.validation());
        entity.setSortOrder(definition.sortOrder());
        entity.setEnabled(definition.enabled());
    }

    private static void applyTo(CustomFieldValueEntity entity, CustomFieldValue value) {
        entity.setEntityType(value.entityType());
        entity.setEntityId(value.entityId());
        entity.setFieldId(value.fieldId());
        entity.setFieldValue(value.value());
    }

    private static CustomFieldDefinition toDomain(CustomFieldDefinitionEntity entity) {
        return CustomFieldDefinition.of(
                entity.getId(),
                entity.getTenantId(),
                entity.getEntityType(),
                CustomFieldCode.of(entity.getCode()),
                entity.getLabel(),
                FieldType.fromExternal(entity.getFieldType()),
                Boolean.TRUE.equals(entity.getRequired()),
                entity.getDefaultValue(),
                entity.getOptions(),
                entity.getValidation(),
                entity.getSortOrder() == null ? 0 : entity.getSortOrder(),
                Boolean.TRUE.equals(entity.getEnabled()));
    }

    private static CustomFieldValue toDomain(CustomFieldValueEntity entity) {
        return CustomFieldValue.of(
                entity.getId(),
                entity.getTenantId(),
                entity.getEntityType(),
                entity.getEntityId(),
                entity.getFieldId(),
                entity.getFieldValue());
    }
}
