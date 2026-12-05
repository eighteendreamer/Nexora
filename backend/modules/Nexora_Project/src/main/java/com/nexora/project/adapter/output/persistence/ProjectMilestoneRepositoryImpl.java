package com.nexora.project.adapter.output.persistence;

import static com.nexora.project.adapter.output.persistence.entity.table.ProjectMilestoneEntityTableDef.PROJECT_MILESTONE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.project.adapter.output.persistence.entity.ProjectMilestoneEntity;
import com.nexora.project.adapter.output.persistence.mapper.ProjectMilestoneMapper;
import com.nexora.project.domain.model.MilestoneStatus;
import com.nexora.project.domain.model.ProjectMilestone;
import com.nexora.project.domain.repository.ProjectMilestoneRepository;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 里程碑仓储实现（MyBatis-Flex）。
 *
 * <p>所有方法都带 {@code tenant_id}，且 {@code findById} / {@code save} / {@code delete}
 * 额外带 {@code project_id}：里程碑是「按项目聚合」的从属实体。
 *
 * <p><strong>{@code save} 的更新用 {@code ignoreNulls = false}</strong>：
 * 里程碑的 {@code completed_at} 与 {@code target_date} 都可以为空，
 * 跳过 null 字段会让「完成后再重开」把旧的 {@code completed_at} 留在库里，
 * 直接撞 {@code ck_project_milestone_completed_consistency}。
 */
@Repository
public class ProjectMilestoneRepositoryImpl implements ProjectMilestoneRepository {

    private final ProjectMilestoneMapper projectMilestoneMapper;
    private final JdbcTemplate jdbcTemplate;

    /**
     * 构造仓储实现。
     *
     * @param projectMilestoneMapper 里程碑 Mapper
     * @param jdbcTemplate           JDBC 模板（用于 GROUP BY 批量聚合计数）
     */
    public ProjectMilestoneRepositoryImpl(
            ProjectMilestoneMapper projectMilestoneMapper, JdbcTemplate jdbcTemplate) {
        this.projectMilestoneMapper = projectMilestoneMapper;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<ProjectMilestone> findByProject(long tenantId, long projectId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_MILESTONE_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_MILESTONE_ENTITY.PROJECT_ID.eq(projectId))
                .orderBy(
                        PROJECT_MILESTONE_ENTITY.SORT_ORDER.asc(),
                        PROJECT_MILESTONE_ENTITY.ID.asc());
        return projectMilestoneMapper.selectListByQuery(wrapper).stream()
                .map(ProjectMilestoneRepositoryImpl::toDomain)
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
                "SELECT project_id, COUNT(*) AS cnt FROM project.project_milestone"
                        + " WHERE tenant_id = ? AND project_id IN (" + placeholders + ")"
                        + " GROUP BY project_id",
                rs -> {
                    counts.put(rs.getLong("project_id"), rs.getLong("cnt"));
                },
                args);
        return counts;
    }

    @Override
    public Optional<ProjectMilestone> findById(long tenantId, long projectId, long milestoneId) {
        return Optional.ofNullable(projectMilestoneMapper.selectOneByQuery(
                        byId(tenantId, projectId, milestoneId)))
                .map(ProjectMilestoneRepositoryImpl::toDomain);
    }

    @Override
    public ProjectMilestone save(ProjectMilestone milestone) {
        ProjectMilestoneEntity entity = toEntity(milestone);
        if (entity.getId() == null) {
            projectMilestoneMapper.insert(entity);
            return toDomain(entity);
        }
        projectMilestoneMapper.updateByQuery(
                entity, false, byId(milestone.tenantId(), milestone.projectId(), milestone.id()));
        return toDomain(entity);
    }

    @Override
    public boolean delete(long tenantId, long projectId, long milestoneId) {
        return projectMilestoneMapper.deleteByQuery(byId(tenantId, projectId, milestoneId)) > 0;
    }

    private static QueryWrapper byId(long tenantId, long projectId, long milestoneId) {
        return QueryWrapper.create()
                .where(PROJECT_MILESTONE_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_MILESTONE_ENTITY.PROJECT_ID.eq(projectId))
                .and(PROJECT_MILESTONE_ENTITY.ID.eq(milestoneId));
    }

    private static ProjectMilestoneEntity toEntity(ProjectMilestone milestone) {
        ProjectMilestoneEntity entity = new ProjectMilestoneEntity();
        entity.setId(milestone.id());
        entity.setTenantId(milestone.tenantId());
        entity.setProjectId(milestone.projectId());
        entity.setName(milestone.name());
        entity.setDescription(milestone.description());
        entity.setStatus(milestone.status().name());
        entity.setTargetDate(milestone.targetDate());
        entity.setCompletedAt(milestone.completedAt());
        entity.setSortOrder(milestone.sortOrder());
        entity.setCreatedAt(milestone.createdAt());
        entity.setCreatedBy(milestone.createdBy());
        entity.setUpdatedAt(milestone.updatedAt());
        entity.setUpdatedBy(milestone.updatedBy());
        return entity;
    }

    private static ProjectMilestone toDomain(ProjectMilestoneEntity entity) {
        return new ProjectMilestone(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getProjectId() == null ? 0L : entity.getProjectId(),
                entity.getName(),
                entity.getDescription(),
                MilestoneStatus.valueOf(entity.getStatus()),
                entity.getTargetDate(),
                entity.getCompletedAt(),
                entity.getSortOrder() == null ? 0 : entity.getSortOrder(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
