package com.nexora.organization.adapter.output.persistence;

import static com.nexora.organization.adapter.output.persistence.entity.table.OrganizationEntityTableDef.ORGANIZATION_ENTITY;

import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.organization.adapter.output.persistence.entity.OrganizationEntity;
import com.nexora.organization.adapter.output.persistence.mapper.OrganizationMapper;
import com.nexora.organization.domain.model.Organization;
import com.nexora.organization.domain.model.OrganizationCode;
import com.nexora.organization.domain.model.OrganizationName;
import com.nexora.organization.domain.model.OrganizationStatus;
import com.nexora.organization.domain.repository.OrganizationRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 企业仓储实现（MyBatis-Flex）。
 *
 * <p>领域模型与持久化实体在此相互转换，保证领域层不出现任何框架类型。
 * 所有查询强制携带 {@code tenantId}：{@code organization} 表是企业定义本身，
 * 不带 {@code organization_id}，这是本模块双层隔离的唯一例外
 * （{@code 03-database-design.md} §2.1）。
 */
@Repository
public class OrganizationRepositoryImpl implements OrganizationRepository {

    private final OrganizationMapper organizationMapper;

    public OrganizationRepositoryImpl(OrganizationMapper organizationMapper) {
        this.organizationMapper = organizationMapper;
    }

    @Override
    public Organization save(Organization organization) {
        OrganizationEntity entity = toEntity(organization);
        if (entity.getId() == null) {
            organizationMapper.insert(entity);
            organization.assignId(entity.getId());
        } else {
            // version 列由 @Column(version = true) 声明，
            // MyBatis-Flex 在更新时自动附加 version 条件并递增
            organizationMapper.update(entity, false);
        }
        return organization;
    }

    @Override
    public Optional<Organization> findById(long tenantId, long organizationId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ORGANIZATION_ENTITY.ID.eq(organizationId))
                .and(ORGANIZATION_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(organizationMapper.selectOneByQuery(wrapper))
                .map(OrganizationRepositoryImpl::toDomain);
    }

    @Override
    public List<Organization> findByIds(long tenantId, Collection<Long> organizationIds) {
        if (organizationIds == null || organizationIds.isEmpty()) {
            return List.of();
        }
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ORGANIZATION_ENTITY.TENANT_ID.eq(tenantId))
                .and(ORGANIZATION_ENTITY.ID.in(organizationIds));
        return organizationMapper.selectListByQuery(wrapper).stream()
                .map(OrganizationRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public Optional<Organization> findByCode(long tenantId, OrganizationCode code) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ORGANIZATION_ENTITY.TENANT_ID.eq(tenantId))
                .and(ORGANIZATION_ENTITY.CODE.eq(code.value()));
        return Optional.ofNullable(organizationMapper.selectOneByQuery(wrapper))
                .map(OrganizationRepositoryImpl::toDomain);
    }

    @Override
    public boolean existsByCode(long tenantId, OrganizationCode code) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ORGANIZATION_ENTITY.TENANT_ID.eq(tenantId))
                .and(ORGANIZATION_ENTITY.CODE.eq(code.value()));
        return organizationMapper.selectCountByQuery(wrapper) > 0L;
    }

    @Override
    public PageSlice<Organization> page(
            long tenantId,
            OrganizationStatus status,
            String keyword,
            int pageNumber,
            int pageSize) {
        QueryWrapper wrapper = QueryWrapper.create().where(ORGANIZATION_ENTITY.TENANT_ID.eq(tenantId));
        if (status != null) {
            wrapper.and(ORGANIZATION_ENTITY.STATUS.eq(status.name()));
        }
        if (keyword != null && !keyword.isBlank()) {
            String pattern = "%" + keyword.trim() + "%";
            wrapper.and(ORGANIZATION_ENTITY.CODE.like(pattern)
                    .or(ORGANIZATION_ENTITY.NAME.like(pattern)));
        }
        wrapper.orderBy(ORGANIZATION_ENTITY.CREATED_AT.desc());

        Page<OrganizationEntity> page =
                organizationMapper.paginate(pageNumber, pageSize, wrapper);
        List<Organization> organizations =
                page.getRecords().stream().map(OrganizationRepositoryImpl::toDomain).toList();
        return new PageSlice<>(organizations, page.getTotalRow(), pageNumber, pageSize);
    }

    private static OrganizationEntity toEntity(Organization organization) {
        OrganizationEntity entity = new OrganizationEntity();
        entity.setId(organization.getId());
        entity.setTenantId(organization.getTenantId());
        entity.setCode(organization.getCode().value());
        entity.setName(organization.getName().value());
        entity.setShortName(
                organization.getShortName() == null ? null : organization.getShortName().value());
        entity.setLogoUrl(organization.getLogoUrl());
        entity.setIndustry(organization.getIndustry());
        entity.setScale(organization.getScale());
        entity.setLegalName(organization.getLegalName());
        entity.setCreditCode(organization.getCreditCode());
        entity.setWebsite(organization.getWebsite());
        entity.setAddress(organization.getAddress());
        entity.setContactName(organization.getContactName());
        entity.setStatus(organization.getStatus().name());
        entity.setVersion(organization.getVersion());
        entity.setCreatedAt(organization.getCreatedAt());
        entity.setCreatedBy(organization.getCreatedBy());
        entity.setUpdatedAt(organization.getUpdatedAt());
        entity.setUpdatedBy(organization.getUpdatedBy());
        return entity;
    }

    private static Organization toDomain(OrganizationEntity entity) {
        return Organization.rehydrate(
                entity.getId(),
                entity.getTenantId(),
                OrganizationCode.of(entity.getCode()),
                OrganizationName.of(entity.getName()),
                OrganizationName.ofNullable(entity.getShortName()),
                entity.getLogoUrl(),
                entity.getIndustry(),
                entity.getScale(),
                entity.getLegalName(),
                entity.getCreditCode(),
                entity.getWebsite(),
                entity.getAddress(),
                entity.getContactName(),
                OrganizationStatus.valueOf(entity.getStatus()),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
