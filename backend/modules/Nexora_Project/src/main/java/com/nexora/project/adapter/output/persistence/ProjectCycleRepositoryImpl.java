package com.nexora.project.adapter.output.persistence;

import static com.nexora.project.adapter.output.persistence.entity.table.ProjectCycleEntityTableDef.PROJECT_CYCLE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.project.adapter.output.persistence.entity.ProjectCycleEntity;
import com.nexora.project.adapter.output.persistence.mapper.ProjectCycleMapper;
import com.nexora.project.domain.model.CycleStatus;
import com.nexora.project.domain.model.DateRange;
import com.nexora.project.domain.model.ProjectCycle;
import com.nexora.project.domain.repository.ProjectCycleRepository;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 迭代仓储实现（MyBatis-Flex）。
 *
 * <p>所有方法都带 {@code tenant_id}，并且 {@code findById} / {@code save} / {@code delete}
 * 额外带 {@code project_id}——迭代是「按项目聚合」的从属实体，
 * 只给 {@code cycleId} 就能改到别的项目的迭代，是典型越权写入。
 *
 * <p><strong>{@code save} 的更新用 {@code ignoreNulls = false}</strong>：
 * 迭代的 {@code closed_at} 与 {@code goal} 都可以为空，跳过 null 字段会让
 * 「关闭迭代后又回退为 {@code PLANNED}」这类操作把旧的 {@code closed_at} 留在库里，
 * 直接撞 {@code ck_project_cycle_closed_consistency}。
 * 聚合本身携带完整状态，因此整行覆盖是安全的。
 */
@Repository
public class ProjectCycleRepositoryImpl implements ProjectCycleRepository {

    private final ProjectCycleMapper projectCycleMapper;
    private final JdbcTemplate jdbcTemplate;

    /**
     * 构造仓储实现。
     *
     * @param projectCycleMapper 迭代 Mapper
     * @param jdbcTemplate       JDBC 模板（用于 GROUP BY 批量聚合计数）
     */
    public ProjectCycleRepositoryImpl(
            ProjectCycleMapper projectCycleMapper, JdbcTemplate jdbcTemplate) {
        this.projectCycleMapper = projectCycleMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<ProjectCycle> findByProject(long tenantId, long projectId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_CYCLE_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_CYCLE_ENTITY.PROJECT_ID.eq(projectId))
                // id 参与排序是为了给同一开始日期的多条迭代一个稳定顺序：
                // 只按 start_date DESC 排，分页时同一天的迭代在不同页里可能重复或遗漏
                .orderBy(PROJECT_CYCLE_ENTITY.START_DATE.desc(), PROJECT_CYCLE_ENTITY.ID.desc());
        return projectCycleMapper.selectListByQuery(wrapper).stream()
                .map(ProjectCycleRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public Map<Long, Long> countByProjects(long tenantId, Collection<Long> projectIds) {
        if (projectIds == null || projectIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = String.join(",", Collections.nCopies(projectIds.size(), "?"));
        Object[] args = new Object[projectIds.size() + 1];
        args[0] = tenantId;
        int idx = 1;
        for (Long id : projectIds) {
            args[idx++] = id;
        }
        Map<Long, Long> counts = new LinkedHashMap<>();
        jdbcTemplate.query(
                "SELECT project_id, COUNT(*) AS cnt FROM project.project_cycle"
                        + " WHERE tenant_id = ? AND project_id IN (" + placeholders + ")"
                        + " GROUP BY project_id",
                rs -> {
                    counts.put(rs.getLong("project_id"), rs.getLong("cnt"));
                },
                args);
        return counts;
    }

    @Override
    public Optional<ProjectCycle> findActive(long tenantId, long projectId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_CYCLE_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_CYCLE_ENTITY.PROJECT_ID.eq(projectId))
                .and(PROJECT_CYCLE_ENTITY.STATUS.eq(CycleStatus.ACTIVE.name()));
        return Optional.ofNullable(projectCycleMapper.selectOneByQuery(wrapper))
                .map(ProjectCycleRepositoryImpl::toDomain);
    }

    @Override
    public Optional<ProjectCycle> findById(long tenantId, long projectId, long cycleId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_CYCLE_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_CYCLE_ENTITY.PROJECT_ID.eq(projectId))
                .and(PROJECT_CYCLE_ENTITY.ID.eq(cycleId));
        return Optional.ofNullable(projectCycleMapper.selectOneByQuery(wrapper))
                .map(ProjectCycleRepositoryImpl::toDomain);
    }

    @Override
    public ProjectCycle save(ProjectCycle cycle) {
        ProjectCycleEntity entity = toEntity(cycle);
        if (entity.getId() == null) {
            projectCycleMapper.insert(entity);
            return toDomain(entity);
        }
        projectCycleMapper.updateByQuery(entity, false, byId(cycle.tenantId(), cycle.projectId(), cycle.id()));
        return toDomain(entity);
    }

    @Override
    public boolean delete(long tenantId, long projectId, long cycleId) {
        return projectCycleMapper.deleteByQuery(byId(tenantId, projectId, cycleId)) > 0;
    }

    private static QueryWrapper byId(long tenantId, long projectId, long cycleId) {
        return QueryWrapper.create()
                .where(PROJECT_CYCLE_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_CYCLE_ENTITY.PROJECT_ID.eq(projectId))
                .and(PROJECT_CYCLE_ENTITY.ID.eq(cycleId));
    }

    private static ProjectCycleEntity toEntity(ProjectCycle cycle) {
        ProjectCycleEntity entity = new ProjectCycleEntity();
        entity.setId(cycle.id());
        entity.setTenantId(cycle.tenantId());
        entity.setProjectId(cycle.projectId());
        entity.setName(cycle.name());
        entity.setGoal(cycle.goal());
        entity.setStatus(cycle.status().name());
        entity.setStartDate(cycle.dateRange().start());
        entity.setEndDate(cycle.dateRange().end());
        entity.setClosedAt(cycle.closedAt());
        entity.setCreatedAt(cycle.createdAt());
        entity.setCreatedBy(cycle.createdBy());
        entity.setUpdatedAt(cycle.updatedAt());
        entity.setUpdatedBy(cycle.updatedBy());
        return entity;
    }

    private static ProjectCycle toDomain(ProjectCycleEntity entity) {
        return new ProjectCycle(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getProjectId() == null ? 0L : entity.getProjectId(),
                entity.getName(),
                entity.getGoal(),
                CycleStatus.valueOf(entity.getStatus()),
                new DateRange(entity.getStartDate(), entity.getEndDate()),
                entity.getClosedAt(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
