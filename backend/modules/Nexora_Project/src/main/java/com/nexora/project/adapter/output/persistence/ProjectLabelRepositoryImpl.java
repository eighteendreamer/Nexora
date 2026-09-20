package com.nexora.project.adapter.output.persistence;

import static com.nexora.project.adapter.output.persistence.entity.table.ProjectLabelEntityTableDef.PROJECT_LABEL_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.project.adapter.output.persistence.entity.ProjectLabelEntity;
import com.nexora.project.adapter.output.persistence.mapper.ProjectLabelMapper;
import com.nexora.project.domain.model.LabelCode;
import com.nexora.project.domain.model.LabelColor;
import com.nexora.project.domain.model.ProjectLabel;
import com.nexora.project.domain.repository.ProjectLabelRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 项目标签仓储实现（MyBatis-Flex）。
 *
 * <p>所有方法都带 {@code tenant_id}，且 {@code findById} / {@code existsByCode} /
 * {@code save} / {@code delete} 额外带 {@code project_id}：标签是<strong>项目内私有</strong>的
 * （决策 D29），项目标识是它身份的一部分，不是可选过滤条件。
 *
 * <p>{@link #existsByCode} 只用于给出可读的 {@code PROJECT_LABEL_CODE_DUPLICATE}；
 * 真正的唯一性由库层 {@code uk_project_label (tenant_id, project_id, code)} 保证——
 * 并发创建同编码时「先查后插」会漏。
 */
@Repository
public class ProjectLabelRepositoryImpl implements ProjectLabelRepository {

    private final ProjectLabelMapper projectLabelMapper;

    /**
     * 构造仓储实现。
     *
     * @param projectLabelMapper 标签 Mapper
     */
    public ProjectLabelRepositoryImpl(ProjectLabelMapper projectLabelMapper) {
        this.projectLabelMapper = projectLabelMapper;
    }

    @Override
    public List<ProjectLabel> findByProject(long tenantId, long projectId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_LABEL_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_LABEL_ENTITY.PROJECT_ID.eq(projectId))
                .orderBy(PROJECT_LABEL_ENTITY.SORT_ORDER.asc(), PROJECT_LABEL_ENTITY.CODE.asc());
        return projectLabelMapper.selectListByQuery(wrapper).stream()
                .map(ProjectLabelRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public Optional<ProjectLabel> findById(long tenantId, long projectId, long labelId) {
        return Optional.ofNullable(
                        projectLabelMapper.selectOneByQuery(byId(tenantId, projectId, labelId)))
                .map(ProjectLabelRepositoryImpl::toDomain);
    }

    @Override
    public boolean existsByCode(long tenantId, long projectId, LabelCode code, Long excludeLabelId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_LABEL_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_LABEL_ENTITY.PROJECT_ID.eq(projectId))
                .and(PROJECT_LABEL_ENTITY.CODE.eq(code.value()));
        if (excludeLabelId != null) {
            wrapper.and(PROJECT_LABEL_ENTITY.ID.ne(excludeLabelId));
        }
        return projectLabelMapper.selectCountByQuery(wrapper) > 0L;
    }

    @Override
    public ProjectLabel save(ProjectLabel label) {
        ProjectLabelEntity entity = toEntity(label);
        if (entity.getId() == null) {
            projectLabelMapper.insert(entity);
            return toDomain(entity);
        }
        projectLabelMapper.updateByQuery(
                entity, false, byId(label.tenantId(), label.projectId(), label.id()));
        return toDomain(entity);
    }

    @Override
    public boolean delete(long tenantId, long projectId, long labelId) {
        return projectLabelMapper.deleteByQuery(byId(tenantId, projectId, labelId)) > 0;
    }

    private static QueryWrapper byId(long tenantId, long projectId, long labelId) {
        return QueryWrapper.create()
                .where(PROJECT_LABEL_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_LABEL_ENTITY.PROJECT_ID.eq(projectId))
                .and(PROJECT_LABEL_ENTITY.ID.eq(labelId));
    }

    private static ProjectLabelEntity toEntity(ProjectLabel label) {
        ProjectLabelEntity entity = new ProjectLabelEntity();
        entity.setId(label.id());
        entity.setTenantId(label.tenantId());
        entity.setProjectId(label.projectId());
        entity.setCode(label.code().value());
        entity.setName(label.name());
        entity.setColor(label.color() == null ? null : label.color().value());
        entity.setSortOrder(label.sortOrder());
        entity.setCreatedAt(label.createdAt());
        entity.setCreatedBy(label.createdBy());
        entity.setUpdatedAt(label.updatedAt());
        entity.setUpdatedBy(label.updatedBy());
        return entity;
    }

    private static ProjectLabel toDomain(ProjectLabelEntity entity) {
        return new ProjectLabel(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getProjectId() == null ? 0L : entity.getProjectId(),
                new LabelCode(entity.getCode()),
                entity.getName(),
                entity.getColor() == null ? null : new LabelColor(entity.getColor()),
                entity.getSortOrder() == null ? 0 : entity.getSortOrder(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
