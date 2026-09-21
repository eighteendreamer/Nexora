package com.nexora.requirement.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.requirement.adapter.output.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/**
 * 需求模板持久化实体，对应 {@code project.requirement_template}。
 *
 * <p><strong>{@code defaultCustomFields} 是 {@code jsonb}，必须显式指定
 * {@link JsonbStringTypeHandler}</strong>：MyBatis 默认的 {@code StringTypeHandler}
 * 用 {@code setString} 绑定参数，PostgreSQL 会把它声明成 {@code varchar}，
 * 而 {@code varchar} 不能隐式转 {@code jsonb}——不指定的话，保存带默认自定义字段的模板
 * 会直接失败：{@code column "default_custom_fields" is of type jsonb but expression is
 * of type character varying}。这类错误只在真实数据库上出现，内存桩与单测都发现不了
 * （M04 的 {@code options} 列、M06 的 {@code filter_json} 列踩过同一个坑）。
 *
 * <p>字段名 {@code defaultCustomFields} 经 camelToUnderline 得到
 * {@code default_custom_fields}，与列名一致。
 *
 * <p><strong>{@code projectId} 可空</strong>：{@code null} = 租户级模板（全租户可用），
 * 非空 = 项目级模板。唯一性由两个**部分唯一索引**保证
 * （{@code uk_requirement_template_project} 与 {@code uk_requirement_template_tenant}），
 * 而不是一个复合唯一约束——SQL 的三值逻辑下 {@code NULL} 不等于 {@code NULL}，
 * 复合唯一约束会让租户级模板可以无限重名，且**不报错**（决策 D37）。
 *
 * <p><strong>没有正文模板列</strong>：正文骨架是内容规范，属知识库范畴（决策 D38 的说明）。
 * 本表只存默认值组合。
 */
@Table(value = "requirement_template", schema = "project")
public class RequirementTemplateEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Long tenantId;

    /** {@code null} = 租户级模板。 */
    private Long projectId;

    private String name;

    private String description;

    /** {@code EPIC} / {@code STORY} / {@code SUBTASK}，可为 {@code null}。 */
    private String defaultType;

    /** M04 {@code PRIORITY} 字典的 item code，可为 {@code null}。 */
    private String defaultPriority;

    private Long defaultOwnerEmployeeId;

    /** 相对创建日的偏移（0–365 天），可为 {@code null}。 */
    private Integer defaultDueOffsetDays;

    /**
     * 自定义字段默认值（{@code {定义id: 值}}）的 JSON 文本，可为 {@code null}。
     *
     * <p>领域层把它建模为 {@code Map<Long, String>}，仓储负责 JSON 文本 ↔ Map 的互转；
     * <strong>本列的写入必须走 {@link JsonbStringTypeHandler}</strong>，理由见类注释。
     *
     * <p>值的合法性<strong>不在本层校验</strong>（保存时合法不代表将来合法，
     * 字段定义会变），校验发生在「从模板创建需求」时。
     */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String defaultCustomFields;

    private Boolean enabled;

    /** 乐观锁版本。 */
    private Long version;

    private Instant createdAt;

    private String createdBy;

    private Instant updatedAt;

    private String updatedBy;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public Long getProjectId() {
        return projectId;
    }

    public void setProjectId(Long projectId) {
        this.projectId = projectId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getDefaultType() {
        return defaultType;
    }

    public void setDefaultType(String defaultType) {
        this.defaultType = defaultType;
    }

    public String getDefaultPriority() {
        return defaultPriority;
    }

    public void setDefaultPriority(String defaultPriority) {
        this.defaultPriority = defaultPriority;
    }

    public Long getDefaultOwnerEmployeeId() {
        return defaultOwnerEmployeeId;
    }

    public void setDefaultOwnerEmployeeId(Long defaultOwnerEmployeeId) {
        this.defaultOwnerEmployeeId = defaultOwnerEmployeeId;
    }

    public Integer getDefaultDueOffsetDays() {
        return defaultDueOffsetDays;
    }

    public void setDefaultDueOffsetDays(Integer defaultDueOffsetDays) {
        this.defaultDueOffsetDays = defaultDueOffsetDays;
    }

    public String getDefaultCustomFields() {
        return defaultCustomFields;
    }

    public void setDefaultCustomFields(String defaultCustomFields) {
        this.defaultCustomFields = defaultCustomFields;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }
}
