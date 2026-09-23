package com.nexora.task.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 任务变更记录持久化实体，对应 {@code project.task_change_log}
 * （{@code V801__task_collaboration.sql}）。
 *
 * <p><strong>只追加、不可变</strong>：本实体没有 {@code updatedAt} / {@code updatedBy}
 * 字段——本表用 {@code changedAt} 作为唯一时间戳（「不可变表无 {@code updated_*}」
 * 这条例外在 M05 的 {@code audit_log}、M07 的 {@code requirement_change_log}
 * 之后第三次适用）。「不可变」由仓储接口的形状保证（它没有 update / delete 方法），
 * 而不是靠注释。
 *
 * <p><strong>{@code asRole} 存枚举名</strong>（{@code OWNER} / {@code MEMBER} /
 * {@code VIEWER} / {@code GOVERNOR} / {@code SYSTEM}，库层
 * {@code ck_task_change_log_as_role}）。领域侧是 {@code AsRole} 枚举，
 * 实体侧刻意用 {@code String}——与 M07 的 {@code RequirementChangeLogEntity}
 * 保持同一形状，转换集中在仓储实现里。
 */
@Table(value = "task_change_log", schema = "project")
public class TaskChangeLogEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Long tenantId;

    private Long taskId;

    /** {@code FIELD} / {@code STATUS} / {@code HIERARCHY} / {@code LINK}。 */
    private String changeType;

    /** {@code FIELD} 类型必填，其它类型必须为空（库层 {@code ck_task_change_log_field}）。 */
    private String fieldName;

    /** 旧值（**已脱敏**），≤ 512 字符。 */
    private String oldValue;

    /** 新值（**已脱敏**），≤ 512 字符。 */
    private String newValue;

    /** 操作人**账号标识**。 */
    private String operatorId;

    /** 操作人**员工标识**，可为 {@code null}。 */
    private Long operatorEmployeeId;

    /** 身份名（{@code AsRole} 的枚举名）。 */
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

    public Long getTaskId() {
        return taskId;
    }

    public void setTaskId(Long taskId) {
        this.taskId = taskId;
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
