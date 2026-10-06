package com.nexora.testcase.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 用例 ↔ 项目标签关联持久化实体，对应 {@code project.test_case_tag}
 * （{@code V903__test_case_collaboration.sql}）。
 *
 * <p>多对多，<strong>不独立成聚合</strong>：领域侧的仓储只返回 / 接收
 * {@code List<Long>}（标签 id）。
 *
 * <p><strong>标签的定义在 M06</strong>（{@code project.project_label}，项目内私有）；
 * M09 只存 {@code label_id}。不建到 {@code project.project_label} 的外键（跨模块）：
 * 标签被 M06 删除后本表会留下孤儿行 → <strong>读时容错</strong>
 * （显示「标签已删除」，{@code 02-domain-model.md} §9.3）。
 *
 * <p>⚠️ <strong>本表与 M08 的 {@code task_label} 有一处结构差异：
 * 本表<u>没有代理键</u></strong>——
 * 主键是<strong>复合的</strong> {@code (test_case_id, label_id)}
 * （{@code V903} 的注释：「同一用例同一个标签只能有一行」<strong>就是这个表的主键</strong>，
 * 加一个 {@code id} 只会多一个需要维护的唯一约束）。
 *
 * <p>因此本实体<strong>把 {@code testCaseId} 声明为 {@code @Id}</strong>
 * （{@code keyType} 为默认的 {@code None}，即「由调用方给出、不自动生成」）：
 * <ul>
 *   <li>{@code BaseMapper.insert} 会把 {@code testCaseId} 与 {@code labelId}
 *       一并写进 INSERT——<strong>这正是我们要的</strong>（两列都必填）</li>
 *   <li>⚠️ <strong>不要用 {@code updateById} / {@code deleteById}</strong>：
 *       它们只按 {@code testCaseId} 定位，会<strong>改/删掉该用例的所有标签行</strong>。
 *       删除一律走 {@code QueryWrapper}（{@code tenant_id + test_case_id}）</li>
 * </ul>
 */
@Table(value = "test_case_tag", schema = "project")
public class TestCaseTagEntity {

    /**
     * 所属用例（<strong>复合主键的一半</strong>）。
     *
     * <p>{@code keyType} 用默认的 {@code KeyType.None}：主键由调用方给出，
     * 库层也没有自增列（本表根本没有 {@code id} 列）。
     */
    @Id
    private Long testCaseId;

    /** 租户隔离第一维。 */
    private Long tenantId;

    /** 标签标识（M06 的 {@code project_label.id}）。**复合主键的另一半**。 */
    private Long labelId;

    private Instant createdAt;

    private String createdBy;

    public Long getTestCaseId() {
        return testCaseId;
    }

    public void setTestCaseId(Long testCaseId) {
        this.testCaseId = testCaseId;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public Long getLabelId() {
        return labelId;
    }

    public void setLabelId(Long labelId) {
        this.labelId = labelId;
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
