package com.nexora.tenant.adapter.output.persistence;

import static com.nexora.tenant.adapter.output.persistence.entity.table.TenantEntityTableDef.TENANT_ENTITY;

import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.tenant.adapter.output.persistence.entity.TenantEntity;
import com.nexora.tenant.adapter.output.persistence.mapper.TenantMapper;
import com.nexora.tenant.domain.model.Tenant;
import com.nexora.tenant.domain.model.TenantCode;
import com.nexora.tenant.domain.model.TenantName;
import com.nexora.tenant.domain.model.TenantStatus;
import com.nexora.tenant.domain.repository.TenantRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 租户仓储实现（MyBatis-Flex）。
 *
 * <p>领域模型与持久化实体在此相互转换，保证领域层不出现任何框架类型。
 * 使用注解处理器生成的 {@code TenantEntityTableDef} 构造类型安全的查询条件。
 */
@Repository
public class TenantRepositoryImpl implements TenantRepository {

    private final TenantMapper tenantMapper;

    public TenantRepositoryImpl(TenantMapper tenantMapper) {
        this.tenantMapper = tenantMapper;
    }

    @Override
    public Tenant save(Tenant tenant) {
        TenantEntity entity = toEntity(tenant);
        if (entity.getId() == null) {
            tenantMapper.insert(entity);
            tenant.assignId(entity.getId());
        } else {
            // version 列由 @Column(version = true) 声明，
            // MyBatis-Flex 在更新时自动附加 version 条件并递增
            tenantMapper.update(entity, false);
        }
        return tenant;
    }

    @Override
    public Optional<Tenant> findById(long id) {
        return Optional.ofNullable(tenantMapper.selectOneById(id)).map(TenantRepositoryImpl::toDomain);
    }

    @Override
    public Optional<Tenant> findByCode(TenantCode code) {
        QueryWrapper wrapper = QueryWrapper.create().where(TENANT_ENTITY.CODE.eq(code.value()));
        return Optional.ofNullable(tenantMapper.selectOneByQuery(wrapper))
                .map(TenantRepositoryImpl::toDomain);
    }

    @Override
    public boolean existsByCode(TenantCode code) {
        QueryWrapper wrapper = QueryWrapper.create().where(TENANT_ENTITY.CODE.eq(code.value()));
        return tenantMapper.selectCountByQuery(wrapper) > 0L;
    }

    @Override
    public PageSlice<Tenant> page(
            TenantStatus status, String keyword, int pageNumber, int pageSize) {
        QueryWrapper wrapper = QueryWrapper.create();
        if (status != null) {
            wrapper.and(TENANT_ENTITY.STATUS.eq(status.name()));
        }
        if (keyword != null && !keyword.isBlank()) {
            String pattern = "%" + keyword.trim() + "%";
            wrapper.and(TENANT_ENTITY.CODE.like(pattern).or(TENANT_ENTITY.NAME.like(pattern)));
        }
        wrapper.orderBy(TENANT_ENTITY.CREATED_AT.desc());

        Page<TenantEntity> page = tenantMapper.paginate(pageNumber, pageSize, wrapper);
        List<Tenant> tenants = page.getRecords().stream().map(TenantRepositoryImpl::toDomain).toList();
        return new PageSlice<>(tenants, page.getTotalRow(), pageNumber, pageSize);
    }

    private static TenantEntity toEntity(Tenant tenant) {
        TenantEntity entity = new TenantEntity();
        entity.setId(tenant.getId());
        entity.setCode(tenant.getCode().value());
        entity.setName(tenant.getName().value());
        entity.setStatus(tenant.getStatus().name());
        entity.setExpiredAt(tenant.getExpiredAt());
        entity.setVersion(tenant.getVersion());
        entity.setCreatedAt(tenant.getCreatedAt());
        entity.setCreatedBy(tenant.getCreatedBy());
        entity.setUpdatedAt(tenant.getUpdatedAt());
        entity.setUpdatedBy(tenant.getUpdatedBy());
        entity.setContactName(tenant.getContactName());
        entity.setContactEmail(tenant.getContactEmail());
        entity.setContactPhone(tenant.getContactPhone());
        entity.setIndustry(tenant.getIndustry());
        entity.setRemark(tenant.getRemark());
        return entity;
    }

    private static Tenant toDomain(TenantEntity entity) {
        return Tenant.rehydrate(
                entity.getId(),
                TenantCode.of(entity.getCode()),
                TenantName.of(entity.getName()),
                TenantStatus.valueOf(entity.getStatus()),
                entity.getExpiredAt(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy(),
                entity.getContactName(),
                entity.getContactEmail(),
                entity.getContactPhone(),
                entity.getIndustry(),
                entity.getRemark());
    }
}
