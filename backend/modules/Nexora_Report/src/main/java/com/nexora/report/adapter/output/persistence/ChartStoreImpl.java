package com.nexora.report.adapter.output.persistence;

import static com.nexora.report.adapter.output.persistence.entity.table.ChartEntityTableDef.CHART_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.report.adapter.output.persistence.entity.ChartEntity;
import com.nexora.report.adapter.output.persistence.mapper.ChartMapper;
import com.nexora.report.domain.ReportErrorCode;
import com.nexora.report.domain.model.Chart;
import com.nexora.report.domain.model.ChartOptions;
import com.nexora.report.domain.model.ChartType;
import com.nexora.report.domain.model.MetricSpec;
import com.nexora.report.domain.repository.ChartStore;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** 图表仓储实现（{@code data.chart}）。 */
@Repository
public class ChartStoreImpl implements ChartStore {

    private final ChartMapper mapper;

    private final ReportJson json;

    /**
     * 构造。
     *
     * @param mapper     图表 Mapper
     * @param jsonMapper JSON 映射器
     */
    public ChartStoreImpl(ChartMapper mapper, JsonMapper jsonMapper) {
        this.mapper = mapper;
        this.json = new ReportJson(jsonMapper);
    }

    @Override
    public Chart insert(Chart chart) {
        ChartEntity entity = toEntity(chart);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_CHART_NAME_DUPLICATE,
                    "已存在同名图表：" + chart.name().value());
        }
        return toDomain(entity);
    }

    @Override
    public Optional<Chart> findById(long tenantId, long id) {
        return Optional.ofNullable(mapper.selectOneByQuery(active(tenantId).and(CHART_ENTITY.ID.eq(id))))
                .map(this::toDomain);
    }

    @Override
    public PageSlice<Chart> search(long tenantId, Long datasetId, int offset, int limit) {
        QueryWrapper query = active(tenantId);
        if (datasetId != null) {
            query.and(CHART_ENTITY.DATASET_ID.eq(datasetId));
        }
        long total = mapper.selectCountByQuery(query);
        int safeLimit = Math.max(1, limit);
        int pageNumber = (Math.max(0, offset) / safeLimit) + 1;
        if (total == 0) {
            return PageSlice.empty(pageNumber, safeLimit);
        }
        query.orderBy(CHART_ENTITY.CREATED_AT.desc()).orderBy(CHART_ENTITY.ID.desc())
                .limit(Math.max(0, offset), safeLimit);
        List<Chart> items = mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
        return new PageSlice<>(items, total, pageNumber, safeLimit);
    }

    @Override
    public Optional<Chart> updateWithVersion(Chart chart) {
        if (chart.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带图表标识（id 不能为空）");
        }
        long expected = chart.version();
        ChartEntity entity = toEntity(chart);
        entity.setVersion(expected + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(CHART_ENTITY.ID.eq(chart.id()))
                .and(CHART_ENTITY.TENANT_ID.eq(chart.tenantId()))
                .and(CHART_ENTITY.VERSION.eq(expected))
                .and(CHART_ENTITY.DELETED_AT.isNull());
        int rows;
        try {
            rows = mapper.updateByQuery(entity, false, wrapper);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_CHART_NAME_DUPLICATE,
                    "已存在同名图表：" + chart.name().value());
        }
        if (rows == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    @Override
    public boolean markDeleted(long tenantId, long id, Instant now) {
        ChartEntity patch = new ChartEntity();
        patch.setDeletedAt(now);
        patch.setUpdatedAt(now);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(CHART_ENTITY.ID.eq(id))
                .and(CHART_ENTITY.TENANT_ID.eq(tenantId))
                .and(CHART_ENTITY.DELETED_AT.isNull());
        return mapper.updateByQuery(patch, true, wrapper) == 1;
    }

    @Override
    public long countByDataset(long tenantId, long datasetId) {
        return mapper.selectCountByQuery(active(tenantId).and(CHART_ENTITY.DATASET_ID.eq(datasetId)));
    }

    @Override
    public List<Chart> findByIds(long tenantId, Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return mapper.selectListByQuery(active(tenantId).and(CHART_ENTITY.ID.in(ids)))
                .stream()
                .map(this::toDomain)
                .toList();
    }

    private static QueryWrapper active(long tenantId) {
        return QueryWrapper.create()
                .from(CHART_ENTITY)
                .where(CHART_ENTITY.TENANT_ID.eq(tenantId))
                .and(CHART_ENTITY.DELETED_AT.isNull());
    }

    private ChartEntity toEntity(Chart chart) {
        ChartEntity entity = new ChartEntity();
        entity.setId(chart.id());
        entity.setTenantId(chart.tenantId());
        entity.setName(chart.name().value());
        entity.setDescription(chart.description());
        entity.setDatasetId(chart.datasetId());
        entity.setChartType(chart.type().name());
        entity.setGroupBy(json.write(chart.groupBy(), "group_by"));
        entity.setMetrics(json.write(chart.metrics(), "metrics"));
        entity.setOptions(json.write(chart.options(), "options"));
        entity.setVersion(chart.version());
        entity.setCreatedAt(chart.createdAt());
        entity.setUpdatedAt(chart.updatedAt());
        entity.setDeletedAt(chart.deletedAt());
        return entity;
    }

    private Chart toDomain(ChartEntity entity) {
        List<String> groupBy = json.readList(entity.getGroupBy(), String.class, "group_by");
        List<MetricSpec> metrics = json.readList(entity.getMetrics(), MetricSpec.class, "metrics");
        ChartOptions options = json.read(entity.getOptions(), ChartOptions.class, "options");
        return Chart.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getName(),
                entity.getDescription(),
                entity.getDatasetId(),
                ChartType.valueOf(entity.getChartType()),
                groupBy,
                metrics,
                options,
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getDeletedAt());
    }
}
