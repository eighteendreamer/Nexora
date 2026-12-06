package com.nexora.organization.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.event.OrganizationCreatedEvent;
import com.nexora.organization.domain.event.OrganizationDisabledEvent;
import com.nexora.organization.domain.event.OrganizationEnabledEvent;
import com.nexora.organization.domain.event.OrganizationUpdatedEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 企业聚合根。
 *
 * <p>对应 {@code 02-domain-model.md} §2。充血模型：状态字段不对外暴露 setter，
 * 所有状态变更必须经过行为方法，由聚合自身校验流转合法性
 * （AGENTS.md：同一规则、状态机只能有一个可信实现）。
 *
 * <p>企业是租户内部的<strong>组织实体</strong>（回答「这个客户内部有哪几个法人/业务主体」），
 * 与 M01 的租户（隔离与计费单位）是两件事。一个租户可有多个企业，创建租户时
 * 自动创建一个同名企业（设计决策 D1）。
 *
 * <p>领域事件由聚合收集，应用服务在持久化后统一发布，避免「事件先于数据落库」
 * 导致订阅方读到不一致状态。
 */
public class Organization {

    /** 已收集但尚未发布的领域事件。 */
    private final List<Object> domainEvents = new ArrayList<>();

    private Long id;
    private final Long tenantId;
    private final OrganizationCode code;
    private OrganizationName name;
    private OrganizationName shortName;
    private String logoUrl;
    private String industry;
    private String scale;
    private String legalName;
    private String creditCode;
    private String website;
    private String address;
    private String contactName;
    private OrganizationStatus status;
    private long version;
    private final Instant createdAt;
    private final String createdBy;
    private Instant updatedAt;
    private String updatedBy;

    @SuppressWarnings("checkstyle:ParameterNumber")
    private Organization(
            Long id,
            Long tenantId,
            OrganizationCode code,
            OrganizationName name,
            OrganizationName shortName,
            String logoUrl,
            String industry,
            String scale,
            OrganizationStatus status,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this.id = id;
        this.tenantId = Objects.requireNonNull(tenantId, "租户标识不能为空");
        this.code = Objects.requireNonNull(code, "企业编码不能为空");
        this.name = Objects.requireNonNull(name, "企业名称不能为空");
        this.shortName = shortName;
        this.logoUrl = logoUrl;
        this.industry = industry;
        this.scale = scale;
        this.status = Objects.requireNonNull(status, "企业状态不能为空");
        this.version = version;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    /**
     * 创建企业。创建后初始状态为 {@link OrganizationStatus#ACTIVE}。
     *
     * @param tenantId   所属租户标识
     * @param code       企业编码，租户内唯一且创建后不可变
     * @param name       企业名称
     * @param shortName  简称，可为 {@code null}
     * @param industry   行业，可为 {@code null}
     * @param scale      规模，可为 {@code null}
     * @param operatorId 操作人
     * @return 新建的企业聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Organization create(
            Long tenantId,
            OrganizationCode code,
            OrganizationName name,
            OrganizationName shortName,
            String industry,
            String scale,
            String operatorId) {
        Instant now = Instant.now();
        Organization organization = new Organization(
                null,
                tenantId,
                code,
                name,
                shortName,
                null,
                industry,
                scale,
                OrganizationStatus.ACTIVE,
                0L,
                now,
                operatorId,
                now,
                operatorId);
        // 主键由数据库生成，此处先以 0 占位，持久化后由 assignId 补齐
        organization.domainEvents.add(
                OrganizationCreatedEvent.of(tenantId, 0L, code.value(), name.value()));
        return organization;
    }

    /**
     * 从持久化数据恢复聚合。恢复过程不产生领域事件。
     *
     * @param id         主键
     * @param tenantId   所属租户标识
     * @param code       企业编码
     * @param name       企业名称
     * @param shortName  简称，可为 {@code null}
     * @param logoUrl    Logo 地址，可为 {@code null}
     * @param industry   行业，可为 {@code null}
     * @param scale      规模，可为 {@code null}
     * @param status     状态
     * @param version    乐观锁版本
     * @param createdAt  创建时间
     * @param createdBy  创建人
     * @param updatedAt  更新时间
     * @param updatedBy  更新人
     * @return 恢复后的企业聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Organization rehydrate(
            Long id,
            Long tenantId,
            OrganizationCode code,
            OrganizationName name,
            OrganizationName shortName,
            String logoUrl,
            String industry,
            String scale,
            OrganizationStatus status,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        return rehydrate(
                id, tenantId, code, name, shortName, logoUrl, industry, scale,
                null, null, null, null, null,
                status, version, createdAt, createdBy, updatedAt, updatedBy);
    }

    /**
     * 从持久化数据恢复聚合（含企业工商与联系信息）。
     *
     * @param id          主键
     * @param tenantId    所属租户标识
     * @param code        企业编码
     * @param name        企业名称
     * @param shortName   简称
     * @param logoUrl     Logo 地址
     * @param industry    行业
     * @param scale       规模
     * @param legalName   法定全称
     * @param creditCode  统一社会信用代码
     * @param website     官网
     * @param address     地址
     * @param contactName 联系人
     * @param status      状态
     * @param version     乐观锁版本
     * @param createdAt   创建时间
     * @param createdBy   创建人
     * @param updatedAt   更新时间
     * @param updatedBy   更新人
     * @return 恢复后的企业聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Organization rehydrate(
            Long id,
            Long tenantId,
            OrganizationCode code,
            OrganizationName name,
            OrganizationName shortName,
            String logoUrl,
            String industry,
            String scale,
            String legalName,
            String creditCode,
            String website,
            String address,
            String contactName,
            OrganizationStatus status,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        Organization org = new Organization(
                id, tenantId, code, name, shortName, logoUrl, industry, scale,
                status, version, createdAt, createdBy, updatedAt, updatedBy);
        org.legalName = legalName;
        org.creditCode = creditCode;
        org.website = website;
        org.address = address;
        org.contactName = contactName;
        return org;
    }

    // ---------------------------------------------------------------- 行为

    /**
     * 修改企业名称与简称。编码不可修改。
     *
     * @param newName      新名称
     * @param newShortName 新简称，可为 {@code null}
     * @param operatorId   操作人
     */
    public void rename(OrganizationName newName, OrganizationName newShortName, String operatorId) {
        Objects.requireNonNull(newName, "企业名称不能为空");
        String oldShort = shortName == null ? null : shortName.value();
        String newShort = newShortName == null ? null : newShortName.value();
        if (this.name.value().equals(newName.value()) && Objects.equals(oldShort, newShort)) {
            return;
        }
        this.name = newName;
        this.shortName = newShortName;
        touch(operatorId);
        domainEvents.add(OrganizationUpdatedEvent.of(tenantId, requireId()));
    }

    /**
     * 修改企业画像：Logo、行业、规模。
     *
     * @param logoUrl    Logo 对象地址，可为 {@code null}
     * @param industry   行业，可为 {@code null}
     * @param scale      规模，可为 {@code null}
     * @param operatorId 操作人
     */
    public void updateProfile(String logoUrl, String industry, String scale, String operatorId) {
        if (Objects.equals(this.logoUrl, logoUrl)
                && Objects.equals(this.industry, industry)
                && Objects.equals(this.scale, scale)) {
            return;
        }
        this.logoUrl = logoUrl;
        this.industry = industry;
        this.scale = scale;
        touch(operatorId);
        domainEvents.add(OrganizationUpdatedEvent.of(tenantId, requireId()));
    }

    /**
     * 更新企业工商与联系信息（法定名称 / 统一信用代码 / 官网 / 地址 / 联系人）。
     *
     * @param legalName   法定全称
     * @param creditCode  统一社会信用代码
     * @param website     官网
     * @param address     办公地址
     * @param contactName 联系人
     * @param operatorId  操作人
     */
    public void updateEnterpriseInfo(
            String legalName,
            String creditCode,
            String website,
            String address,
            String contactName,
            String operatorId) {
        String normLegal = normalizeNullable(legalName);
        String normCredit = normalizeNullable(creditCode);
        String normWebsite = normalizeNullable(website);
        String normAddress = normalizeNullable(address);
        String normContact = normalizeNullable(contactName);
        if (Objects.equals(this.legalName, normLegal)
                && Objects.equals(this.creditCode, normCredit)
                && Objects.equals(this.website, normWebsite)
                && Objects.equals(this.address, normAddress)
                && Objects.equals(this.contactName, normContact)) {
            return;
        }
        this.legalName = normLegal;
        this.creditCode = normCredit;
        this.website = normWebsite;
        this.address = normAddress;
        this.contactName = normContact;
        touch(operatorId);
        if (this.id != null) {
            domainEvents.add(OrganizationUpdatedEvent.of(tenantId, this.id));
        }
    }

    private static String normalizeNullable(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim();
    }

    /**
     * 停用企业。仅允许 {@code ACTIVE -> DISABLED}。
     *
     * <p>停用不设终态：企业停用是运营动作，客户可能恢复使用（§2.3）。
     *
     * @param reason     停用原因
     * @param operatorId 操作人
     */
    public void disable(String reason, String operatorId) {
        if (status != OrganizationStatus.ACTIVE) {
            throw illegalTransition("停用", OrganizationStatus.ACTIVE);
        }
        this.status = OrganizationStatus.DISABLED;
        touch(operatorId);
        domainEvents.add(OrganizationDisabledEvent.of(tenantId, requireId(), normalize(reason)));
    }

    /**
     * 启用企业。仅允许 {@code DISABLED -> ACTIVE}。
     *
     * @param reason     启用原因
     * @param operatorId 操作人
     */
    public void enable(String reason, String operatorId) {
        if (status != OrganizationStatus.DISABLED) {
            throw illegalTransition("启用", OrganizationStatus.DISABLED);
        }
        this.status = OrganizationStatus.ACTIVE;
        touch(operatorId);
        domainEvents.add(OrganizationEnabledEvent.of(tenantId, requireId(), normalize(reason)));
    }

    // ---------------------------------------------------------------- 查询

    /**
     * 断言企业处于可用状态，否则拒绝新增下级。
     *
     * <p>「禁用后不允许在该企业下新增部门、团队、员工」这一不变式由本方法承载，
     * 使规则只有一处实现（AGENTS.md）。已有数据仍可查询，便于导出与迁移。
     *
     * @param action 被拒绝的动作描述，用于错误信息
     * @throws NexoraException 企业已停用
     */
    public void assertActive(String action) {
        if (status != OrganizationStatus.ACTIVE) {
            throw new NexoraException(
                    OrganizationErrorCode.ORGANIZATION_DISABLED,
                    "企业 " + code.value() + " 已停用，无法执行：" + action);
        }
    }

    /**
     * 企业当前是否可用。
     *
     * @return 状态为 {@code ACTIVE} 返回 {@code true}
     */
    public boolean isActive() {
        return status == OrganizationStatus.ACTIVE;
    }

    /**
     * 取出并清空已收集的领域事件。
     *
     * @return 不可变的领域事件列表
     */
    public List<Object> pullDomainEvents() {
        List<Object> events = List.copyOf(domainEvents);
        domainEvents.clear();
        return events;
    }

    /**
     * 回填主键。持久化后由仓储调用，使已收集的事件能带上真实企业标识。
     *
     * @param id 主键
     */
    public void assignId(Long id) {
        this.id = id;
        for (int i = 0; i < domainEvents.size(); i++) {
            Object event = domainEvents.get(i);
            if (event instanceof OrganizationCreatedEvent created && created.organizationId() == 0L) {
                domainEvents.set(
                        i,
                        OrganizationCreatedEvent.of(
                                created.tenantId(), id, created.code(), created.name()));
            }
        }
    }

    // ---------------------------------------------------------------- 内部

    private NexoraException illegalTransition(String action, OrganizationStatus expected) {
        return new NexoraException(
                OrganizationErrorCode.ILLEGAL_STATUS_TRANSITION,
                "企业 " + code.value() + " 当前状态为 " + status
                        + "，执行「" + action + "」要求状态为 " + expected);
    }

    private long requireId() {
        if (id == null) {
            throw new IllegalStateException("企业尚未持久化，无法产生带标识的领域事件");
        }
        return id;
    }

    private static String normalize(String reason) {
        return reason == null ? "" : reason.trim();
    }

    private void touch(String operatorId) {
        this.updatedAt = Instant.now();
        this.updatedBy = operatorId;
    }

    // ---------------------------------------------------------------- 访问器

    public Long getId() {
        return id;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public OrganizationCode getCode() {
        return code;
    }

    public OrganizationName getName() {
        return name;
    }

    public OrganizationName getShortName() {
        return shortName;
    }

    public String getLogoUrl() {
        return logoUrl;
    }

    public String getIndustry() {
        return industry;
    }

    public String getScale() {
        return scale;
    }

    public String getLegalName() {
        return legalName;
    }

    public String getCreditCode() {
        return creditCode;
    }

    public String getWebsite() {
        return website;
    }

    public String getAddress() {
        return address;
    }

    public String getContactName() {
        return contactName;
    }

    public OrganizationStatus getStatus() {
        return status;
    }

    public long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    /** @return 已收集但未发布的领域事件（只读视图，测试用）。 */
    public List<Object> peekDomainEvents() {
        return Collections.unmodifiableList(domainEvents);
    }
}
