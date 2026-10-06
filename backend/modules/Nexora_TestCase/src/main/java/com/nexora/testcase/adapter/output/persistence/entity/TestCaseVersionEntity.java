package com.nexora.testcase.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/**
 * 用例版本快照持久化实体，对应 {@code project.test_case_version}
 * （{@code V902__test_case_versions.sql}）。
 *
 * <p><strong>★ 本表是 M09 唯一的 {@code jsonb} 列所在</strong>
 * （{@code 02-domain-model.md} §7、{@code 01-module-design.md} §4.4 决策 D4a）。
 *
 * <p><strong>{@code snapshot} 的写入必须走
 * {@link com.nexora.core.common.persistence.JsonbStringTypeHandler}</strong>：
 * MyBatis 默认的 {@code StringTypeHandler} 用 {@code setString} 绑定，
 * PostgreSQL 会把它声明为 {@code varchar}，而 {@code varchar} 不能隐式转成
 * {@code jsonb}，插入直接失败：
 * <pre>column "snapshot" is of type jsonb but expression is of type character varying</pre>
 * 这个错误<strong>只在真正写库时出现</strong>，单元测试与内存桩都发现不了。
 * 该场景已在真实 PostgreSQL 18 上<strong>实测复现</strong>
 * （{@code 03-database-design.md} §14.2 用例 A），不是理论风险。
 *
 * <p><strong>本表只追加、不可变</strong>：<strong>没有 {@code updated_at} /
 * {@code updated_by}</strong>——用表的形状强制不可变（没有更新列，
 * 就无法表达「这一版被改过」）。因此本实体也<strong>没有对应的 setter 使用场景</strong>：
 * 仓储只 insert，不 update。
 *
 * <p><strong>{@code uk_test_case_version_no} 是「只追加」的护栏</strong>：
 * 重复追加同一 {@code (test_case_id, version_no)} 会被拒绝，
 * 而不是静默产生两条内容可能不同的历史。
 *
 * <p><strong>{@code snapshot} 用 {@code String} 而不是 Map / JsonNode</strong>：
 * 领域层不引入 JSON 库（那会把序列化细节带进领域模型），
 * 库层的 {@code jsonb} 列会做<strong>真正的语法校验</strong>。
 * 实体这一层只做「文本进出」。
 */
@Table(value = "test_case_version", schema = "project")
public class TestCaseVersionEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户隔离第一维；库层 {@code ck_test_case_version_tenant_positive} 要求正数。 */
    private Long tenantId;

    /** 所属用例。 */
    private Long testCaseId;

    /** 版本号，**用例内**递增，从 1 开始（{@code uk_test_case_version_no}）。 */
    private Integer versionNo;

    /**
     * 用例的完整快照（JSON 对象）。
     *
     * <p><strong>写入必须走 {@code JsonbStringTypeHandler}</strong>，理由见类注释。
     * 库层有两条 CHECK 兜底：{@code jsonb_typeof(snapshot) = 'object'}
     * 与 {@code octet_length(snapshot::text) <= 1048576}。
     */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String snapshot;

    /** 变更摘要，可为 {@code null}，≤ 500 字符。 */
    private String changeSummary;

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

    public Integer getVersionNo() {
        return versionNo;
    }

    public void setVersionNo(Integer versionNo) {
        this.versionNo = versionNo;
    }

    public String getSnapshot() {
        return snapshot;
    }

    public void setSnapshot(String snapshot) {
        this.snapshot = snapshot;
    }

    public String getChangeSummary() {
        return changeSummary;
    }

    public void setChangeSummary(String changeSummary) {
        this.changeSummary = changeSummary;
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
