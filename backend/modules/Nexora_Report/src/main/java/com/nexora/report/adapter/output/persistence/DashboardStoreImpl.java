package com.nexora.report.adapter.output.persistence;

import static com.nexora.report.adapter.output.persistence.entity.table.DashboardEntityTableDef.DASHBOARD_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.report.adapter.output.persistence.entity.DashboardEntity;
import com.nexora.report.adapter.output.persistence.mapper.DashboardMapper;
import com.nexora.report.domain.ReportErrorCode;
import com.nexora.report.domain.model.Dashboard;
import com.nexora.report.domain.model.DashboardItem;
import com.nexora.report.domain.repository.DashboardStore;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** 看板仓储实现（{@code data.dashboard}）。 */
@Repository
public class DashboardStoreImpl implements DashboardStore {

    private final DashboardMapper mapper;

    private final ReportJson json;

    /**
     * 构造。
     *
     * @param mapper     看板 Mapper
     * @param jsonMapper JSON 映射器
     */
    public DashboardStoreImpl(DashboardMapper mapper, JsonMapper jsonMapper) {
        this.mapper = mapper;
        this.json = new ReportJson(jsonMapper);
    }

    @Override
    public Dashboard insert(Dashboard dashboard) {
        DashboardEntity entity = toEntity(dashboard);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_DASHBOARD_NAME_DUPLICATE,
                    "已存在同名看板：" + dashboard.name().value());
        }
        return toDomain(entity);
    }

    @Override
    public Optional<Dashboard> findById(long tenantId, long id) {
        return Optional.ofNullable(
                        mapper.selectOneByQuery(active(tenantId).and(DASHBOARD_ENTITY.ID.eq(id))))
                .map(this::toDomain);
    }

    @Override
    public PageSlice<Dashboard> search(long tenantId, int offset, int limit) {
        QueryWrapper query = active(tenantId);
        long total = mapper.selectCountByQuery(query);
        int safeLimit = Math.max(1, limit);
        int pageNumber = (Math.max(0, offset) / safeLimit) + 1;
        if (total == 0) {
            return PageSlice.empty(pageNumber, safeLimit);
        }
        query.orderBy(DASHBOARD_ENTITY.CREATED_AT.desc()).orderBy(DASHBOARD_ENTITY.ID.desc())
                .limit(Math.max(0, offset), safeLimit);
        List<Dashboard> items = mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
        return new PageSlice<>(items, total, pageNumber, safeLimit);
    }

    @Override
    public Optional<Dashboard> updateWithVersion(Dashboard dashboard) {
        if (dashboard.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带看板标识（id 不能为空）");
        }
        long expected = dashboard.version();
        DashboardEntity entity = toEntity(dashboard);
        entity.setVersion(expected + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DASHBOARD_ENTITY.ID.eq(dashboard.id()))
                .and(DASHBOARD_ENTITY.TENANT_ID.eq(dashboard.tenantId()))
                .and(DASHBOARD_ENTITY.VERSION.eq(expected))
                .and(DASHBOARD_ENTITY.DELETED_AT.isNull());
        int rows;
        try {
            rows = mapper.updateByQuery(entity, false, wrapper);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    ReportErrorCode.REPORT_DASHBOARD_NAME_DUPLICATE,
                    "已存在同名看板：" + dashboard.name().value());
        }
        if (rows == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    @Override
    public boolean markDeleted(long tenantId, long id, Instant now) {
        DashboardEntity patch = new DashboardEntity();
        patch.setDeletedAt(now);
        patch.setUpdatedAt(now);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DASHBOARD_ENTITY.ID.eq(id))
                .and(DASHBOARD_ENTITY.TENANT_ID.eq(tenantId))
                .and(DASHBOARD_ENTITY.DELETED_AT.isNull());
        return mapper.updateByQuery(patch, true, wrapper) == 1;
    }

    private static QueryWrapper active(long tenantId) {
        return QueryWrapper.create()
                .from(DASHBOARD_ENTITY)
                .where(DASHBOARD_ENTITY.TENANT_ID.eq(tenantId))
                .and(DASHBOARD_ENTITY.DELETED_AT.isNull());
    }

    private DashboardEntity toEntity(Dashboard dashboard) {
        DashboardEntity entity = new DashboardEntity();
        entity.setId(dashboard.id());
        entity.setTenantId(dashboard.tenantId());
        entity.setName(dashboard.name().value());
        entity.setDescription(dashboard.description());
        entity.setItems(json.write(dashboard.items(), "items"));
        entity.setVersion(dashboard.version());
        entity.setCreatedAt(dashboard.createdAt());
        entity.setUpdatedAt(dashboard.updatedAt());
        entity.setDeletedAt(dashboard.deletedAt());
        return entity;
    }

    private Dashboard toDomain(DashboardEntity entity) {
        List<DashboardItem> items = json.readList(entity.getItems(), DashboardItem.class, "items");
        return Dashboard.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getName(),
                entity.getDescription(),
                items,
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getDeletedAt());
    }
}
