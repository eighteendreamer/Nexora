package com.nexora.project.adapter.output.persistence;

import static com.nexora.project.adapter.output.persistence.entity.table.ProjectViewEntityTableDef.PROJECT_VIEW_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.project.adapter.output.persistence.entity.ProjectViewEntity;
import com.nexora.project.adapter.output.persistence.mapper.ProjectViewMapper;
import com.nexora.project.domain.model.ProjectView;
import com.nexora.project.domain.model.ViewFilter;
import com.nexora.project.domain.model.ViewLayout;
import com.nexora.project.domain.repository.ProjectViewRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 项目视图仓储实现（MyBatis-Flex）。
 *
 * <p><strong>{@link #findByProject} 的可见性过滤在 SQL 里完成</strong>：
 * 条件 {@code shared = true OR owner_id = ?} 与分页/计数是同一个查询的一部分。
 * 若改成「先查全量再在 Java 里过滤」，调用方很容易漏写过滤而把别人的私有视图
 * 泄露出去——而这类错误不会报错。
 *
 * <p>{@link #findById} <strong>刻意不带可见性过滤</strong>：私有视图的判定需要
 * 「查看者是谁」以及「他是不是项目 OWNER」，后者要读成员表。过滤放在本层会让
 * 「查不到」与「查得到但不可见」混在一起；接口约定由调用方把两者映射为
 * 同一个 {@code PROJECT_VIEW_NOT_FOUND}（不泄露存在性）。
 *
 * <p>{@code filter_json} 是 {@code jsonb}，写入必须经过实体上的
 * {@link com.nexora.core.common.persistence.JsonbStringTypeHandler}——本层只负责把领域文本原样交给它。
 */
@Repository
public class ProjectViewRepositoryImpl implements ProjectViewRepository {

    private final ProjectViewMapper projectViewMapper;

    /**
     * 构造仓储实现。
     *
     * @param projectViewMapper 视图 Mapper
     */
    public ProjectViewRepositoryImpl(ProjectViewMapper projectViewMapper) {
        this.projectViewMapper = projectViewMapper;
    }

    @Override
    public List<ProjectView> findByProject(long tenantId, long projectId, String viewerId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_VIEW_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_VIEW_ENTITY.PROJECT_ID.eq(projectId))
                // 「共享的 + 我自己的私有视图」。and/or 由框架补括号，
                // 不会退化成「(tenant AND project AND shared) OR owner_id」而跨项目泄露
                .and(PROJECT_VIEW_ENTITY.SHARED.eq(Boolean.TRUE)
                        .or(PROJECT_VIEW_ENTITY.OWNER_ID.eq(viewerId)))
                .orderBy(PROJECT_VIEW_ENTITY.ID.asc());
        return projectViewMapper.selectListByQuery(wrapper).stream()
                .map(ProjectViewRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public Optional<ProjectView> findById(long tenantId, long projectId, long viewId) {
        return Optional.ofNullable(
                        projectViewMapper.selectOneByQuery(byId(tenantId, projectId, viewId)))
                .map(ProjectViewRepositoryImpl::toDomain);
    }

    @Override
    public long countByProject(long tenantId, long projectId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_VIEW_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_VIEW_ENTITY.PROJECT_ID.eq(projectId));
        return projectViewMapper.selectCountByQuery(wrapper);
    }

    @Override
    public ProjectView save(ProjectView view) {
        ProjectViewEntity entity = toEntity(view);
        if (entity.getId() == null) {
            // 不做「按名称查后覆盖」：同项目同创建者的重名由库层 uk_project_view_name 拒绝，
            // 静默覆盖会让「我建了一个新视图」变成「我改掉了一个旧视图」
            projectViewMapper.insert(entity);
            return toDomain(entity);
        }
        projectViewMapper.updateByQuery(
                entity, false, byId(view.tenantId(), view.projectId(), view.id()));
        return toDomain(entity);
    }

    @Override
    public boolean delete(long tenantId, long projectId, long viewId) {
        return projectViewMapper.deleteByQuery(byId(tenantId, projectId, viewId)) > 0;
    }

    private static QueryWrapper byId(long tenantId, long projectId, long viewId) {
        return QueryWrapper.create()
                .where(PROJECT_VIEW_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_VIEW_ENTITY.PROJECT_ID.eq(projectId))
                .and(PROJECT_VIEW_ENTITY.ID.eq(viewId));
    }

    private static ProjectViewEntity toEntity(ProjectView view) {
        ProjectViewEntity entity = new ProjectViewEntity();
        entity.setId(view.id());
        entity.setTenantId(view.tenantId());
        entity.setProjectId(view.projectId());
        entity.setName(view.name());
        entity.setLayout(view.layout().name());
        entity.setFilterJson(view.filter() == null ? null : view.filter().json());
        entity.setGroupBy(view.groupBy());
        entity.setSortSpec(view.sortSpec());
        entity.setShared(view.shared());
        entity.setOwnerId(view.ownerId());
        entity.setCreatedAt(view.createdAt());
        entity.setCreatedBy(view.createdBy());
        entity.setUpdatedAt(view.updatedAt());
        entity.setUpdatedBy(view.updatedBy());
        return entity;
    }

    private static ProjectView toDomain(ProjectViewEntity entity) {
        return new ProjectView(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getProjectId() == null ? 0L : entity.getProjectId(),
                entity.getName(),
                ViewLayout.valueOf(entity.getLayout()),
                entity.getFilterJson() == null ? null : new ViewFilter(entity.getFilterJson()),
                entity.getGroupBy(),
                entity.getSortSpec(),
                Boolean.TRUE.equals(entity.getShared()),
                entity.getOwnerId(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
