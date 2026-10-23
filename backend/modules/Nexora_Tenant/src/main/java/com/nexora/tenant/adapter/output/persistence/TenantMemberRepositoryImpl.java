package com.nexora.tenant.adapter.output.persistence;

import static com.nexora.tenant.adapter.output.persistence.entity.table.TenantMemberEntityTableDef.TENANT_MEMBER_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.tenant.adapter.output.persistence.entity.TenantMemberEntity;
import com.nexora.tenant.adapter.output.persistence.mapper.TenantMemberMapper;
import com.nexora.tenant.domain.model.MemberStatus;
import com.nexora.tenant.domain.model.MemberType;
import com.nexora.tenant.domain.model.TenantMember;
import com.nexora.tenant.domain.repository.TenantMemberRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 租户成员仓储实现。
 *
 * <p>所有查询均强制携带 tenantId 条件——这是租户数据隔离在仓储层的强制手段
 * （设计文档 05-permission-matrix.md 第 5 节），业务代码无法绕过。
 */
@Repository
public class TenantMemberRepositoryImpl implements TenantMemberRepository {

    private final TenantMemberMapper tenantMemberMapper;

    public TenantMemberRepositoryImpl(TenantMemberMapper tenantMemberMapper) {
        this.tenantMemberMapper = tenantMemberMapper;
    }

    @Override
    public TenantMember save(TenantMember member) {
        TenantMemberEntity entity = toEntity(member);
        if (entity.getId() == null) {
            tenantMemberMapper.insert(entity);
            member.assignId(entity.getId());
        } else {
            tenantMemberMapper.update(entity, false);
        }
        return member;
    }

    @Override
    public Optional<TenantMember> findByTenantAndUser(long tenantId, String userId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TENANT_MEMBER_ENTITY.TENANT_ID.eq(tenantId))
                .and(TENANT_MEMBER_ENTITY.USER_ID.eq(userId));
        return Optional.ofNullable(tenantMemberMapper.selectOneByQuery(wrapper))
                .map(TenantMemberRepositoryImpl::toDomain);
    }

    @Override
    public List<TenantMember> findActiveByTenant(long tenantId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TENANT_MEMBER_ENTITY.TENANT_ID.eq(tenantId))
                .and(TENANT_MEMBER_ENTITY.STATUS.eq(MemberStatus.ACTIVE.name()))
                .orderBy(TENANT_MEMBER_ENTITY.JOINED_AT.asc());
        return tenantMemberMapper.selectListByQuery(wrapper).stream()
                .map(TenantMemberRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public long countActiveOwners(long tenantId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(TENANT_MEMBER_ENTITY.TENANT_ID.eq(tenantId))
                .and(TENANT_MEMBER_ENTITY.STATUS.eq(MemberStatus.ACTIVE.name()))
                .and(TENANT_MEMBER_ENTITY.MEMBER_TYPE.eq(MemberType.OWNER.name()));
        return tenantMemberMapper.selectCountByQuery(wrapper);
    }

    @Override
    public List<Long> findActiveTenantIdsByUser(String userId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .select(TENANT_MEMBER_ENTITY.TENANT_ID)
                .where(TENANT_MEMBER_ENTITY.USER_ID.eq(userId))
                .and(TENANT_MEMBER_ENTITY.STATUS.eq(MemberStatus.ACTIVE.name()));
        return tenantMemberMapper.selectListByQuery(wrapper).stream()
                .map(TenantMemberEntity::getTenantId)
                .toList();
    }

    private static TenantMemberEntity toEntity(TenantMember member) {
        TenantMemberEntity entity = new TenantMemberEntity();
        entity.setId(member.getId());
        entity.setTenantId(member.getTenantId());
        entity.setUserId(member.getUserId());
        entity.setMemberType(member.getMemberType().name());
        entity.setStatus(member.getStatus().name());
        entity.setJoinedAt(member.getJoinedAt());
        entity.setCreatedAt(member.getCreatedAt());
        entity.setCreatedBy(member.getCreatedBy());
        entity.setUpdatedAt(member.getUpdatedAt());
        entity.setUpdatedBy(member.getUpdatedBy());
        return entity;
    }

    private static TenantMember toDomain(TenantMemberEntity entity) {
        return TenantMember.rehydrate(
                entity.getId(),
                entity.getTenantId(),
                entity.getUserId(),
                MemberType.valueOf(entity.getMemberType()),
                MemberStatus.valueOf(entity.getStatus()),
                entity.getJoinedAt(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
