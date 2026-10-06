package com.nexora.testcase.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 用例变更记录持久化实体，对应 {@code project.test_case_change_log}
 * （{@code V903__test_case_collaboration.sql}）。
 *
 * <p><strong>本表只追加、不可变</strong>：<strong>没有 {@code updated_at} /
 * {@code updated_by}</strong>——用表的形状强制不可变。
 * 逐字照抄 M07 的 {@code requirement_change_log}、M08 的 {@code task_change_log}。
 * 因此本实体也<strong>没有对应的 setter 使用场景</strong>：仓储只 insert，不 update。
 *
 * <p><strong>{@code change_type} 的七个取值必须与
 * {@code ck_test_case_change_log_type} 逐字一致</strong>：
 * {@code CREATED} / {@code UPDATED} / {@code STATUS} / {@code STEPS} /
 * {@code LINK} / {@code TAG} / {@code VERSION}。
 * 两边不一致的后果是<strong>静默失败</strong>——领域层放行但库层拒绝。
 *
 * <p><strong>{@code old_value} / {@code new_value} 是已脱敏的可读摘要</strong>
 * （各 ≤ 1000 字符）：<strong>不写用例正文</strong>
 * （描述 / 前置条件 / 预期结果，可能各 20000 字符，写进 {@code varchar(1000)}
 * 会被截断，截断后的「旧值」比没有更误导），
 * 也不写步骤内容、附件 {@code storageKey}、版本 {@code snapshot}。
 * 这些字段只记「它变了」这个事实（如 {@code "3 步"} / {@code "5 步"}）。
 *
 * <p><strong>没有特殊类型列</strong>：本表没有 {@code jsonb}。
 */
@Table(value = "test_case_change_log", schema = "project")
public class TestCaseChangeLogEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户隔离第一维；库层 {@code ck_test_case_change_log_tenant_positive} 要求正数。 */
    private Long tenantId;

    /** 所属用例。 */
    private Long testCaseId;

    /** 变更分类（7 取值之一，见类注释）。 */
    private String changeType;

    /** 字段名；{@code change_type = 'UPDATED'} 时必填，其余必须为空。≤ 64 字符。 */
    private String fieldName;

    /** 旧值（**已脱敏**），可为 {@code null}，≤ 1000 字符。 */
    private String oldValue;

    /** 新值（**已脱敏**），可为 {@code null}，≤ 1000 字符。 */
    private String newValue;

    private Instant createdAt;

    private String createdBy;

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

    public Long getTestCaseId() {
        return testCaseId;
    }

    public void setTestCaseId(Long testCaseId) {
        this.testCaseId = testCaseId;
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
}
