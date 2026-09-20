package com.nexora.project.adapter.output.persistence;

import static com.nexora.project.adapter.output.persistence.entity.table.ProjectDocLinkEntityTableDef.PROJECT_DOC_LINK_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.project.adapter.output.persistence.entity.ProjectDocLinkEntity;
import com.nexora.project.adapter.output.persistence.mapper.ProjectDocLinkMapper;
import com.nexora.project.domain.model.DocLinkUrl;
import com.nexora.project.domain.model.ProjectDocLink;
import com.nexora.project.domain.repository.ProjectDocLinkRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 项目文档链接仓储实现（MyBatis-Flex）。
 *
 * <p>所有方法都带 {@code tenant_id}，且 {@code findById} / {@code save} / {@code delete}
 * 额外带 {@code project_id}：链接是「按项目聚合」的从属实体。
 *
 * <p>URL 的协议白名单由领域值对象在构造时校验、库层
 * {@code ck_project_doc_link_url_scheme} 兜底，本层不重复校验——
 * 三层各自校验同一件事只会让「哪一层才是权威」变得含糊。
 */
@Repository
public class ProjectDocLinkRepositoryImpl implements ProjectDocLinkRepository {

    private final ProjectDocLinkMapper projectDocLinkMapper;

    /**
     * 构造仓储实现。
     *
     * @param projectDocLinkMapper 文档链接 Mapper
     */
    public ProjectDocLinkRepositoryImpl(ProjectDocLinkMapper projectDocLinkMapper) {
        this.projectDocLinkMapper = projectDocLinkMapper;
    }

    @Override
    public List<ProjectDocLink> findByProject(long tenantId, long projectId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_DOC_LINK_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_DOC_LINK_ENTITY.PROJECT_ID.eq(projectId))
                .orderBy(PROJECT_DOC_LINK_ENTITY.SORT_ORDER.asc(), PROJECT_DOC_LINK_ENTITY.ID.asc());
        return projectDocLinkMapper.selectListByQuery(wrapper).stream()
                .map(ProjectDocLinkRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public Optional<ProjectDocLink> findById(long tenantId, long projectId, long docLinkId) {
        return Optional.ofNullable(
                        projectDocLinkMapper.selectOneByQuery(byId(tenantId, projectId, docLinkId)))
                .map(ProjectDocLinkRepositoryImpl::toDomain);
    }

    @Override
    public long countByProject(long tenantId, long projectId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(PROJECT_DOC_LINK_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_DOC_LINK_ENTITY.PROJECT_ID.eq(projectId));
        return projectDocLinkMapper.selectCountByQuery(wrapper);
    }

    @Override
    public ProjectDocLink save(ProjectDocLink docLink) {
        ProjectDocLinkEntity entity = toEntity(docLink);
        if (entity.getId() == null) {
            projectDocLinkMapper.insert(entity);
            return toDomain(entity);
        }
        projectDocLinkMapper.updateByQuery(
                entity, false, byId(docLink.tenantId(), docLink.projectId(), docLink.id()));
        return toDomain(entity);
    }

    @Override
    public boolean delete(long tenantId, long projectId, long docLinkId) {
        return projectDocLinkMapper.deleteByQuery(byId(tenantId, projectId, docLinkId)) > 0;
    }

    private static QueryWrapper byId(long tenantId, long projectId, long docLinkId) {
        return QueryWrapper.create()
                .where(PROJECT_DOC_LINK_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROJECT_DOC_LINK_ENTITY.PROJECT_ID.eq(projectId))
                .and(PROJECT_DOC_LINK_ENTITY.ID.eq(docLinkId));
    }

    private static ProjectDocLinkEntity toEntity(ProjectDocLink docLink) {
        ProjectDocLinkEntity entity = new ProjectDocLinkEntity();
        entity.setId(docLink.id());
        entity.setTenantId(docLink.tenantId());
        entity.setProjectId(docLink.projectId());
        entity.setTitle(docLink.title());
        entity.setUrl(docLink.url().value());
        entity.setSortOrder(docLink.sortOrder());
        entity.setCreatedAt(docLink.createdAt());
        entity.setCreatedBy(docLink.createdBy());
        entity.setUpdatedAt(docLink.updatedAt());
        entity.setUpdatedBy(docLink.updatedBy());
        return entity;
    }

    private static ProjectDocLink toDomain(ProjectDocLinkEntity entity) {
        return new ProjectDocLink(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getProjectId() == null ? 0L : entity.getProjectId(),
                entity.getTitle(),
                new DocLinkUrl(entity.getUrl()),
                entity.getSortOrder() == null ? 0 : entity.getSortOrder(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
