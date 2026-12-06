package com.nexora.report.adapter.output.persistence;

import static com.nexora.report.adapter.output.persistence.entity.table.DatasetEntityTableDef.DATASET_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.report.adapter.output.persistence.entity.DatasetEntity;
import com.nexora.report.adapter.output.persistence.mapper.DatasetMapper;
import com.nexora.report.domain.ReportErrorCode;
import com.nexora.report.domain.model.ColumnMeta;
import com.nexora.report.domain.model.Dataset;
import com.nexora.report.domain.model.DatasetParameter;
import com.nexora.report.domain.repository.DatasetStore;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * 数据集仓储实现（{@code data.dataset}）。
 *
 * <p>⚠️ 重名只有一处翻译（{@code DuplicateKeyException} → 409）——
 * 不在服务层「先查再插」（那是两个事务之间的竞态）。
 */
@Repository
public class DatasetStoreImpl implements DatasetStore {

    private final DatasetMapper mapper;

    private final ReportJson json;

    /**
     * 构造。
     *
     * @param mapper     数据集 Mapper
     * @param jsonMapper JSON 映射器（jsonb 往返）
     */
    public DatasetStoreImpl(DatasetMapper mapper, JsonMapper jsonMapper) {
        this.mapper = mapper;
        this.json = new ReportJson(jsonMapper);
    }

    @Override
    public Dataset insert(Dataset dataset) {
        DatasetEntity entity = toEntity(dataset);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_DATASET_NAME_DUPLICATE,
                    "已存在同名数据集：" + dataset.name().value());
        }
        return toDomain(entity);
    }

    @Override
    public Optional<Dataset> findById(long tenantId, long id) {
        return Optional.ofNullable(mapper.selectOneByQuery(active(tenantId).and(DATASET_ENTITY.ID.eq(id))))
                .map(this::toDomain);
    }

    @Override
    public PageSlice<Dataset> search(long tenantId, String keyword, int offset, int limit) {
        QueryWrapper query = active(tenantId);
        if (keyword != null && !keyword.isBlank()) {
            query.and(DATASET_ENTITY.NAME.like("%" + keyword.trim() + "%"));
        }
        long total = mapper.selectCountByQuery(query);
        int safeLimit = Math.max(1, limit);
        int pageNumber = (Math.max(0, offset) / safeLimit) + 1;
        if (total == 0) {
            return PageSlice.empty(pageNumber, safeLimit);
        }
        query.orderBy(DATASET_ENTITY.CREATED_AT.desc()).orderBy(DATASET_ENTITY.ID.desc())
                .limit(Math.max(0, offset), safeLimit);
        List<Dataset> items = mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
        return new PageSlice<>(items, total, pageNumber, safeLimit);
    }

    @Override
    public Optional<Dataset> updateWithVersion(Dataset dataset) {
        if (dataset.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带数据集标识（id 不能为空）");
        }
        long expected = dataset.version();
        DatasetEntity entity = toEntity(dataset);
        entity.setVersion(expected + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DATASET_ENTITY.ID.eq(dataset.id()))
                .and(DATASET_ENTITY.TENANT_ID.eq(dataset.tenantId()))
                .and(DATASET_ENTITY.VERSION.eq(expected))
                .and(DATASET_ENTITY.DELETED_AT.isNull());
        int rows;
        try {
            rows = mapper.updateByQuery(entity, false, wrapper);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_DATASET_NAME_DUPLICATE,
                    "已存在同名数据集：" + dataset.name().value());
        }
        if (rows == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    @Override
    public boolean markDeleted(long tenantId, long id, Instant now) {
        DatasetEntity patch = new DatasetEntity();
        patch.setDeletedAt(now);
        patch.setUpdatedAt(now);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DATASET_ENTITY.ID.eq(id))
                .and(DATASET_ENTITY.TENANT_ID.eq(tenantId))
                .and(DATASET_ENTITY.DELETED_AT.isNull());
        // ⚠️ ignoreNulls = true：这是**部分更新**（只写两列）
        return mapper.updateByQuery(patch, true, wrapper) == 1;
    }

    @Override
    public List<Dataset> findAll(long tenantId) {
        return mapper.selectListByQuery(active(tenantId)).stream().map(this::toDomain).toList();
    }

    private static QueryWrapper active(long tenantId) {
        return QueryWrapper.create()
                .from(DATASET_ENTITY)
                .where(DATASET_ENTITY.TENANT_ID.eq(tenantId))
                .and(DATASET_ENTITY.DELETED_AT.isNull());
    }

    private DatasetEntity toEntity(Dataset dataset) {
        DatasetEntity entity = new DatasetEntity();
        entity.setId(dataset.id());
        entity.setTenantId(dataset.tenantId());
        entity.setName(dataset.name().value());
        entity.setDescription(dataset.description());
        entity.setConnectionId(dataset.connectionId());
        entity.setProjectId(dataset.projectId());
        entity.setSqlText(dataset.sql().value());
        entity.setParameters(json.write(dataset.parameters(), "parameters"));
        entity.setColumnsSnapshot(json.write(dataset.columns(), "columns_snapshot"));
        entity.setValidatedAt(dataset.validatedAt());
        entity.setVersion(dataset.version());
        entity.setCreatedAt(dataset.createdAt());
        entity.setUpdatedAt(dataset.updatedAt());
        entity.setDeletedAt(dataset.deletedAt());
        return entity;
    }

    private Dataset toDomain(DatasetEntity entity) {
        List<DatasetParameter> parameters =
                json.readList(entity.getParameters(), DatasetParameter.class, "parameters");
        List<ColumnMeta> columns = entity.getColumnsSnapshot() == null
                ? null
                : json.readList(entity.getColumnsSnapshot(), ColumnMeta.class, "columns_snapshot");
        return Dataset.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getName(),
                entity.getDescription(),
                entity.getConnectionId(),
                entity.getProjectId(),
                entity.getSqlText(),
                parameters,
                columns,
                entity.getValidatedAt(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getDeletedAt());
    }
}
