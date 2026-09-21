package com.nexora.requirement.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 需求变更记录持久化实体，对应 {@code project.requirement_change_log}。
 *
 * <p><strong>只追加、不可变</strong>：本表用 {@code changedAt} 作为唯一时间戳，
 * <strong>没有 {@code created_at} / {@code updated_at}</strong>——「不可变表无
 * {@code updated_*}」这条例外在 M05 的 {@code audit_log} 上第一次适用，这里第二次适用。
 * 不可变性由仓储接口的形状强制（{@code RequirementChangeLogRepository} 里
 * 没有任何 {@code update} / {@code delete} 方法），而不是靠约定。
 *
 * <p><strong>{@code oldValue} / {@code newValue} 的内容禁令</strong>
 * （{@code 01-module-design.md} §4.6.2）：不写需求正文，也不写自定义字段取值。
 * 正文可能几千字，写进 {@code varchar(512)} 会被截断，而截断后的「旧值」比没有更误导；
 * 自定义字段的取值可能是敏感信息（脱敏只认键值形态，认不出「一段看起来正常的敏感信息」）。
 *
 * <p><strong>字段名与变更类型双向蕴含</strong>：库层
 * {@code ck_requirement_change_log_field} 要求
 * {@code (change_type = 'FIELD') = (field_name IS NOT NULL)}——只有 {@code FIELD}
 * 携带 {@code fieldName}，其余三种必须为空。
 */
@Table(value = "requirement_change_log", schema = "project")
public class RequirementChangeLogEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Long tenantId;

    private Long requirementId;

    /** {@code FIELD} / {@code STATUS} / {@code HIERARCHY} / {@code LINK}。 */
    private String changeType;

    /** 字段名；{@code changeType = FIELD} 时必填，其它类型必须为空。 */
    private String fieldName;

    /** 旧值（已脱敏），≤ 512 字符，可为 {@code null}。 */
    private String oldValue;

    /** 新值（已脱敏），≤ 512 字符，可为 {@code null}。 */
    private String newValue;

    /** 操作人**账号标识**（与 {@code requirement.created_by} 同空间）。 */
    private String operatorId;

    /** 操作人**员工标识**（M02 的 {@code employee.id}），可为 {@code null}。 */
    private Long operatorEmployeeId;

    /** {@code OWNER} / {@code MEMBER} / {@code VIEWER} / {@code GOVERNOR} / {@code SYSTEM}。 */
    private String asRole;

    private Instant changedAt;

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

    public Long getRequirementId() {
        return requirementId;
    }

    public void setRequirementId(Long requirementId) {
        this.requirementId = requirementId;
    }

    public String getChangeType() {
        return changeType;
    }

    public void setChangeType(String changeType) {
        this.changeType = changeType;
    }

    public String getFieldName() {
        return fieldName;
    }

    public void setFieldName(String fieldName) {
        this.fieldName = fieldName;
    }

    public String getOldValue() {
        return oldValue;
    }

    public void setOldValue(String oldValue) {
        this.oldValue = oldValue;
    }

    public String getNewValue() {
        return newValue;
    }

    public void setNewValue(String newValue) {
        this.newValue = newValue;
    }

    public String getOperatorId() {
        return operatorId;
    }

    public void setOperatorId(String operatorId) {
        this.operatorId = operatorId;
    }

    public Long getOperatorEmployeeId() {
        return operatorEmployeeId;
    }

    public void setOperatorEmployeeId(Long operatorEmployeeId) {
        this.operatorEmployeeId = operatorEmployeeId;
    }

    public String getAsRole() {
        return asRole;
    }

    public void setAsRole(String asRole) {
        this.asRole = asRole;
    }

    public Instant getChangedAt() {
        return changedAt;
    }

    public void setChangedAt(Instant changedAt) {
        this.changedAt = changedAt;
    }
}
