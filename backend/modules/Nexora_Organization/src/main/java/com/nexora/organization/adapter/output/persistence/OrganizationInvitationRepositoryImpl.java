package com.nexora.organization.adapter.output.persistence;

import static com.nexora.organization.adapter.output.persistence.entity.table.OrganizationInvitationEntityTableDef.ORGANIZATION_INVITATION_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.organization.adapter.output.persistence.entity.OrganizationInvitationEntity;
import com.nexora.organization.adapter.output.persistence.mapper.OrganizationInvitationMapper;
import com.nexora.organization.domain.model.Email;
import com.nexora.organization.domain.model.InvitationStatus;
import com.nexora.organization.domain.model.OrganizationInvitation;
import com.nexora.organization.domain.repository.OrganizationInvitationRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 企业邀请仓储实现（MyBatis-Flex）。
 *
 * <p>{@code findByToken} 是刻意的跨企业查询：接受邀请时用户尚未归属任何企业，
 * 由令牌本身确定企业（{@code 04-api-contract.md} §7.4）。令牌是全局唯一的高熵随机值。
 */
@Repository
public class OrganizationInvitationRepositoryImpl implements OrganizationInvitationRepository {

    private final OrganizationInvitationMapper invitationMapper;

    public OrganizationInvitationRepositoryImpl(OrganizationInvitationMapper invitationMapper) {
        this.invitationMapper = invitationMapper;
    }

    @Override
    public OrganizationInvitation save(OrganizationInvitation invitation) {
        OrganizationInvitationEntity entity = toEntity(invitation);
        if (entity.getId() == null) {
            invitationMapper.insert(entity);
            invitation.assignId(entity.getId());
        } else {
            invitationMapper.update(entity, false);
        }
        return invitation;
    }

    @Override
    public boolean acceptIfPending(long invitationId, java.time.Instant acceptedAt, String operator) {
        // ⚠️ 用**补丁实体 + ignoreNulls=true**：只写这四列，不把其余列刷成 NULL
        //    （`updateByQuery(…, false, …)` 会把实体里为 null 的列显式写进 SET）。
        OrganizationInvitationEntity patch = new OrganizationInvitationEntity();
        patch.setStatus(InvitationStatus.ACCEPTED.name());
        patch.setAcceptedAt(acceptedAt);
        patch.setUpdatedAt(acceptedAt);
        patch.setUpdatedBy(operator);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ORGANIZATION_INVITATION_ENTITY.ID.eq(invitationId))
                .and(ORGANIZATION_INVITATION_ENTITY.STATUS.eq(InvitationStatus.PENDING.name()));
        return invitationMapper.updateByQuery(patch, true, wrapper) == 1;
    }

    @Override
    public Optional<OrganizationInvitation> findById(
            long tenantId, long organizationId, long invitationId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ORGANIZATION_INVITATION_ENTITY.ID.eq(invitationId))
                .and(ORGANIZATION_INVITATION_ENTITY.TENANT_ID.eq(tenantId))
                .and(ORGANIZATION_INVITATION_ENTITY.ORGANIZATION_ID.eq(organizationId));
        return Optional.ofNullable(invitationMapper.selectOneByQuery(wrapper))
                .map(OrganizationInvitationRepositoryImpl::toDomain);
    }

    @Override
    public Optional<OrganizationInvitation> findByToken(String token) {
        QueryWrapper wrapper =
                QueryWrapper.create().where(ORGANIZATION_INVITATION_ENTITY.TOKEN.eq(token));
        return Optional.ofNullable(invitationMapper.selectOneByQuery(wrapper))
                .map(OrganizationInvitationRepositoryImpl::toDomain);
    }

    @Override
    public List<OrganizationInvitation> findByOrganization(
            long tenantId, long organizationId, InvitationStatus status) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ORGANIZATION_INVITATION_ENTITY.TENANT_ID.eq(tenantId))
                .and(ORGANIZATION_INVITATION_ENTITY.ORGANIZATION_ID.eq(organizationId));
        if (status != null) {
            wrapper.and(ORGANIZATION_INVITATION_ENTITY.STATUS.eq(status.name()));
        }
        wrapper.orderBy(ORGANIZATION_INVITATION_ENTITY.CREATED_AT.desc());
        return invitationMapper.selectListByQuery(wrapper).stream()
                .map(OrganizationInvitationRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public long countByOrganization(long tenantId, long organizationId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ORGANIZATION_INVITATION_ENTITY.TENANT_ID.eq(tenantId))
                .and(ORGANIZATION_INVITATION_ENTITY.ORGANIZATION_ID.eq(organizationId));
        return invitationMapper.selectCountByQuery(wrapper);
    }

    private static OrganizationInvitationEntity toEntity(OrganizationInvitation invitation) {
        OrganizationInvitationEntity entity = new OrganizationInvitationEntity();
        entity.setId(invitation.getId());
        entity.setTenantId(invitation.getTenantId());
        entity.setOrganizationId(invitation.getOrganizationId());
        entity.setEmployeeId(invitation.getEmployeeId());
        entity.setEmail(invitation.getEmail().value());
        entity.setToken(invitation.getToken());
        entity.setStatus(invitation.getStatus().name());
        entity.setExpiresAt(invitation.getExpiresAt());
        entity.setAcceptedAt(invitation.getAcceptedAt());
        entity.setInvitedBy(invitation.getInvitedBy());
        entity.setCreatedAt(invitation.getCreatedAt());
        entity.setCreatedBy(invitation.getCreatedBy());
        entity.setUpdatedAt(invitation.getUpdatedAt());
        entity.setUpdatedBy(invitation.getUpdatedBy());
        return entity;
    }

    private static OrganizationInvitation toDomain(OrganizationInvitationEntity entity) {
        return OrganizationInvitation.rehydrate(
                entity.getId(),
                entity.getTenantId(),
                entity.getOrganizationId(),
                entity.getEmployeeId(),
                Email.of(entity.getEmail()),
                entity.getToken(),
                InvitationStatus.valueOf(entity.getStatus()),
                entity.getExpiresAt(),
                entity.getAcceptedAt(),
                entity.getInvitedBy(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
