package com.nexora.tenant.application;

import com.nexora.core.audit.AuditEvent;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.tenant.application.command.AddTenantMemberCommand;
import com.nexora.tenant.application.command.ChangeTenantStatusCommand;
import com.nexora.tenant.application.command.CreateTenantCommand;
import com.nexora.tenant.application.command.PutTenantFeatureCommand;
import com.nexora.tenant.application.command.PutTenantSettingCommand;
import com.nexora.tenant.application.command.RemoveTenantMemberCommand;
import com.nexora.tenant.application.command.UpdateTenantCommand;
import com.nexora.tenant.application.command.UpdateTenantMemberCommand;
import com.nexora.tenant.domain.TenantErrorCode;
import com.nexora.tenant.domain.model.FeatureKey;
import com.nexora.tenant.domain.model.MemberType;
import com.nexora.tenant.domain.model.SettingKey;
import com.nexora.tenant.domain.model.SettingValue;
import com.nexora.tenant.domain.model.SettingValueType;
import com.nexora.tenant.domain.model.Tenant;
import com.nexora.tenant.domain.model.TenantCode;
import com.nexora.tenant.domain.model.TenantFeature;
import com.nexora.tenant.domain.model.TenantMember;
import com.nexora.tenant.domain.model.TenantName;
import com.nexora.tenant.domain.model.TenantSetting;
import com.nexora.tenant.domain.repository.TenantFeatureRepository;
import com.nexora.tenant.domain.repository.TenantMemberRepository;
import com.nexora.tenant.domain.repository.TenantRepository;
import com.nexora.tenant.domain.repository.TenantSettingRepository;
import com.nexora.tenant.domain.service.TenantCodeUniquenessPolicy;
import com.nexora.tenant.domain.service.TenantOwnershipPolicy;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 租户写用例。
 *
 * <p>职责：编排聚合、仓储、领域服务与事件发布，本身不承载业务规则——
 * 规则在聚合与领域服务中，这里只负责「按什么顺序调用谁」。
 *
 * <p>领域事件统一在**持久化之后**发布，避免订阅方在数据落库前读到不一致状态。
 * 事务提交时机由 Spring Modulith 的 {@code @ApplicationModuleListener} 保证
 * （订阅方默认 AFTER_COMMIT）。
 */
@Service
public class TenantCommandService {

    private static final Logger log = LoggerFactory.getLogger(TenantCommandService.class);

    private final TenantRepository tenantRepository;
    private final TenantMemberRepository memberRepository;
    private final TenantSettingRepository settingRepository;
    private final TenantFeatureRepository featureRepository;
    private final TenantCodeUniquenessPolicy codeUniquenessPolicy;
    private final TenantOwnershipPolicy ownershipPolicy;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    @SuppressWarnings("checkstyle:ParameterNumber")
    public TenantCommandService(
            TenantRepository tenantRepository,
            TenantMemberRepository memberRepository,
            TenantSettingRepository settingRepository,
            TenantFeatureRepository featureRepository,
            TenantCodeUniquenessPolicy codeUniquenessPolicy,
            TenantOwnershipPolicy ownershipPolicy,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.tenantRepository = tenantRepository;
        this.memberRepository = memberRepository;
        this.settingRepository = settingRepository;
        this.featureRepository = featureRepository;
        this.codeUniquenessPolicy = codeUniquenessPolicy;
        this.ownershipPolicy = ownershipPolicy;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
    }

    // ------------------------------------------------------------ 租户生命周期

    /**
     * 创建租户。
     *
     * <p>幂等语义（设计决策 D16）：编码已存在且租户未归档时，返回既有租户而非报错。
     *
     * @param command    创建命令
     * @param operatorId 操作人
     * @return 新建或既有的租户
     */
    @Transactional
    public Tenant createTenant(CreateTenantCommand command, String operatorId) {
        TenantCode code = TenantCode.of(command.code());

        var existing = tenantRepository.findByCode(code);
        if (existing.isPresent()) {
            Tenant tenant = existing.get();
            if (tenant.getStatus() == com.nexora.tenant.domain.model.TenantStatus.ARCHIVED) {
                throw new NexoraException(
                        TenantErrorCode.TENANT_CODE_DUPLICATED,
                        "租户编码 " + code.value() + " 已被已归档的租户占用，不可复用");
            }
            log.info("租户编码 {} 已存在，返回既有租户 id={}", code.value(), tenant.getId());
            return tenant;
        }

        codeUniquenessPolicy.assertAvailable(code);

        Tenant tenant = Tenant.create(
                code,
                TenantName.of(command.name()),
                command.expiredAt(),
                command.contactName(),
                command.contactEmail(),
                command.contactPhone(),
                command.industry(),
                command.remark(),
                operatorId);
        tenantRepository.save(tenant);

        TenantMember owner = TenantMember.create(
                tenant.getId(), command.ownerUserId(), MemberType.OWNER, operatorId);
        memberRepository.save(owner);

        // 所有者成员已建立，回填创建事件里的 owner：owner 是成员聚合的事实，
        // Tenant.create 时成员尚不存在，只能先占位（见 Tenant.assignOwner）。
        // 少了这一步，M03 订阅方拿到的 ownerUserId 恒为 null，TENANT_OWNER
        // 永远不会被自动分配，新建租户的所有者拿不到任何权限（O-20）。
        tenant.assignOwner(command.ownerUserId());

        // 刻意不在创建时把默认配置/开关写成本租户的记录：
        // 那样会让「租户覆盖」与「平台默认」无法区分，且平台默认值变更后
        // 无法传导到未显式覆盖的租户。默认值统一由 TenantDefaults 在读取时解析。
        publish(tenant.pullDomainEvents());
        publish(owner.pullDomainEvents());

        audit("tenant.create", String.valueOf(tenant.getId()), false, "创建租户 " + code.value());
        log.info("租户创建完成 id={} code={}", tenant.getId(), code.value());
        return tenant;
    }

    /**
     * 修改租户名称与到期时间。
     *
     * @param tenantId   租户标识
     * @param command    修改命令
     * @param operatorId 操作人
     * @return 修改后的租户
     */
    @Transactional
    public Tenant updateTenant(long tenantId, UpdateTenantCommand command, String operatorId) {
        Tenant tenant = requireTenant(tenantId);
        if (command.name() != null && !command.name().isBlank()) {
            tenant.rename(TenantName.of(command.name()), operatorId);
        }
        if (Boolean.TRUE.equals(command.clearExpiredAt())) {
            tenant.renew(null, operatorId);
        } else if (command.expiredAt() != null) {
            tenant.renew(command.expiredAt(), operatorId);
        }
        tenant.updateProfile(
                command.contactName(),
                command.contactEmail(),
                command.contactPhone(),
                command.industry(),
                command.remark(),
                operatorId);
        tenantRepository.save(tenant);
        publish(tenant.pullDomainEvents());
        audit("tenant.update", String.valueOf(tenantId), false, "name=" + tenant.getName().value());
        return tenant;
    }

    /**
     * 变更租户状态（启用 / 禁用 / 归档）。
     *
     * @param tenantId   租户标识
     * @param command    状态变更命令
     * @param operatorId 操作人
     * @return 变更后的租户
     */
    @Transactional
    public Tenant changeStatus(
            long tenantId, ChangeTenantStatusCommand command, String operatorId) {
        if (!command.confirmed()) {
            throw new NexoraException(
                    TenantErrorCode.CONFIRMATION_REQUIRED,
                    "变更租户状态属高危操作，需二次确认");
        }
        Tenant tenant = requireTenant(tenantId);
        String reason = command.reason() == null ? "" : command.reason();

        switch (command.action()) {
            case ENABLE -> tenant.activate(reason, operatorId);
            case DISABLE -> tenant.disable(reason, operatorId);
            case ARCHIVE -> tenant.archive(reason, operatorId);
            default -> throw new NexoraException(
                    TenantErrorCode.ILLEGAL_STATUS_TRANSITION,
                    "不支持的状态变更动作：" + command.action());
        }

        tenantRepository.save(tenant);
        publish(tenant.pullDomainEvents());

        audit(
                "tenant." + command.action().name().toLowerCase(java.util.Locale.ROOT),
                String.valueOf(tenantId),
                true,
                reason);
        log.info(
                "租户状态变更 id={} action={} 新状态={}",
                tenantId,
                command.action(),
                tenant.getStatus());
        return tenant;
    }

    // ------------------------------------------------------------ 配置

    /**
     * 写入（新增或覆盖）租户配置。
     *
     * @param tenantId   租户标识
     * @param command    写入命令
     * @param operatorId 操作人
     * @return 配置聚合
     */
    @Transactional
    public TenantSetting putSetting(
            long tenantId, PutTenantSettingCommand command, String operatorId) {
        requireTenant(tenantId);
        SettingKey key = SettingKey.of(command.key());
        SettingValue value = new SettingValue(
                command.value(), SettingValueType.valueOf(command.valueType()));

        TenantSetting setting = settingRepository
                .findByTenantAndKey(tenantId, key)
                .orElseGet(() -> TenantSetting.create(tenantId, key, value, operatorId));
        setting.changeValue(value, operatorId);
        settingRepository.save(setting);
        publish(setting.pullDomainEvents());
        // ⚠️ 写配置**必须**留痕（`04-api-contract` §一：「写接口全部审计」）——
        //    2026-10-21 全链路冒烟发现这里漏了：改了租户配置，审计里一条都没有。
        //    ⚠️ 明细只记**键**，不记值：配置值可能含密钥类内容（§57）。
        audit("tenant.setting.update", String.valueOf(tenantId), false, "键 " + key.value());
        return setting;
    }

    /**
     * 删除租户配置，删除后回退到平台默认值。
     *
     * @param tenantId   租户标识
     * @param key        配置键
     * @param operatorId 操作人
     * @return 是否确实删除了记录
     */
    @Transactional
    public boolean deleteSetting(long tenantId, String key, String operatorId) {
        requireTenant(tenantId);
        SettingKey settingKey = SettingKey.of(key);
        boolean deleted = settingRepository.deleteByTenantAndKey(tenantId, settingKey);
        if (deleted) {
            publish(List.of(
                    com.nexora.tenant.domain.event.TenantSettingChangedEvent.of(
                            tenantId, settingKey.value(), null, null)));
            // 删除配置 = 「回退到平台默认」，是一次**会影响行为的写**，同样要留痕
            audit("tenant.setting.delete", String.valueOf(tenantId), false,
                    "键 " + settingKey.value());
        }
        return deleted;
    }

    // ------------------------------------------------------------ 开关

    /**
     * 写入租户功能开关。
     *
     * @param tenantId   租户标识
     * @param command    写入命令
     * @param operatorId 操作人
     * @return 开关聚合
     */
    @Transactional
    public TenantFeature putFeature(
            long tenantId, PutTenantFeatureCommand command, String operatorId) {
        requireTenant(tenantId);
        FeatureKey featureKey = FeatureKey.of(command.featureKey());

        TenantFeature feature = featureRepository
                .findByTenantAndKey(tenantId, featureKey)
                .orElseGet(() -> TenantFeature.create(
                        tenantId, featureKey, command.enabled(), command.config(), operatorId));
        feature.change(command.enabled(), command.config(), operatorId);
        featureRepository.save(feature);
        publish(feature.pullDomainEvents());

        audit(
                "tenant.feature.update",
                String.valueOf(tenantId),
                true,
                "开关 " + featureKey.value() + " = " + command.enabled());
        return feature;
    }

    // ------------------------------------------------------------ 成员

    /**
     * 添加租户成员。已存在且处于 REMOVED 状态时复用记录并恢复。
     *
     * @param tenantId   租户标识
     * @param command    添加命令
     * @param operatorId 操作人
     * @return 成员聚合
     */
    @Transactional
    public TenantMember addMember(
            long tenantId, AddTenantMemberCommand command, String operatorId) {
        requireTenant(tenantId);
        MemberType memberType = MemberType.valueOf(command.memberType());

        var existing = memberRepository.findByTenantAndUser(tenantId, command.userId());
        TenantMember member;
        if (existing.isPresent()) {
            member = existing.get();
            if (member.isActive()) {
                throw new NexoraException(
                        TenantErrorCode.TENANT_MEMBER_DUPLICATED,
                        "用户 " + command.userId() + " 已是租户 " + tenantId + " 的成员");
            }
            member.restore(memberType, operatorId);
        } else {
            member = TenantMember.create(tenantId, command.userId(), memberType, operatorId);
        }
        memberRepository.save(member);
        publish(member.pullDomainEvents());
        audit(
                "tenant.member.add",
                tenantId + ":" + command.userId(),
                memberType == MemberType.OWNER,
                "memberType=" + memberType);
        return member;
    }

    /**
     * 修改成员类型。降级所有者时校验租户仍保留至少一个所有者。
     *
     * @param tenantId   租户标识
     * @param userId     用户标识
     * @param command    修改命令
     * @param operatorId 操作人
     * @return 成员聚合
     */
    @Transactional
    public TenantMember updateMemberType(
            long tenantId, String userId, UpdateTenantMemberCommand command, String operatorId) {
        requireTenant(tenantId);
        MemberType newType = MemberType.valueOf(command.memberType());
        TenantMember member = requireMember(tenantId, userId);

        boolean wasOwner = member.isOwner();
        boolean remainsOwner = newType == MemberType.OWNER;
        ownershipPolicy.assertOwnerRetained(tenantId, wasOwner, remainsOwner);

        member.changeType(newType, operatorId);
        memberRepository.save(member);
        publish(member.pullDomainEvents());
        audit(
                "tenant.member.update_type",
                tenantId + ":" + userId,
                wasOwner || remainsOwner,
                "memberType=" + newType);
        return member;
    }

    /**
     * 移除成员。移除最后一个所有者会被拒绝。
     *
     * @param tenantId   租户标识
     * @param userId     用户标识
     * @param command    移除命令
     * @param operatorId 操作人
     */
    @Transactional
    public void removeMember(
            long tenantId, String userId, RemoveTenantMemberCommand command, String operatorId) {
        requireTenant(tenantId);
        TenantMember member = requireMember(tenantId, userId);

        ownershipPolicy.assertOwnerRetained(tenantId, member.isOwner(), false);

        member.remove(command.reason(), operatorId);
        memberRepository.save(member);
        publish(member.pullDomainEvents());
        audit(
                "tenant.member.remove",
                tenantId + ":" + userId,
                true,
                command.reason() == null ? "" : command.reason());
    }

    // ------------------------------------------------------------ 内部

    private Tenant requireTenant(long tenantId) {
        return tenantRepository
                .findById(tenantId)
                .orElseThrow(() -> new NexoraException(
                        TenantErrorCode.TENANT_NOT_FOUND, "租户不存在，id=" + tenantId));
    }

    private TenantMember requireMember(long tenantId, String userId) {
        return memberRepository
                .findByTenantAndUser(tenantId, userId)
                .filter(TenantMember::isActive)
                .orElseThrow(() -> new NexoraException(
                        TenantErrorCode.TENANT_MEMBER_NOT_FOUND,
                        "租户 " + tenantId + " 中不存在生效成员 " + userId));
    }

    private void publish(List<Object> events) {
        events.forEach(eventPublisher::publishEvent);
    }

    private void audit(String action, String resourceId, boolean highRisk, String detail) {
        auditPublisher.publish(new AuditEvent(
                action,
                "tenant",
                resourceId,
                TenantContext.get(),
                null,
                true,
                highRisk,
                detail,
                Instant.now()));
    }
}
