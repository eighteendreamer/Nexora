package com.nexora.testcase.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 测试步骤持久化实体，对应 {@code project.test_case_step}
 * （{@code V901__test_case_core.sql}）。
 *
 * <p><strong>步骤是独立表但不成聚合</strong>（{@code 02-domain-model.md} §6）：
 * 它有主键、有自己的表，但**不通过仓储逐个增删改**——
 * 唯一的写路径是 {@code TestCaseStepRepository.replaceAll}（整组替换）。
 *
 * <p><strong>为什么步骤用独立表而不是 {@code jsonb} 数组</strong>
 * （{@code V901} 的注释已述）：{@code ck_test_case_step_expected_not_blank}
 * 这条「每步必须有预期结果」的约束<strong>在 jsonb 数组里表达不了</strong>。
 * 库层能表达的约束越多，绕过应用层的直接写入就越不可能产生脏数据。
 *
 * <p><strong>{@code uk_test_case_step_no} 防重复但<u>防不了空洞</u></strong>：
 * {@code 1, 2, 5} 满足唯一性。因此
 * {@code TestCaseStepRepository.findCasesWithNonContiguousStepNos} 的巡检
 * 是唯一能发现空洞的检查。
 *
 * <p><strong>{@code expected_result} 必填</strong>（与用例级的同名可空列不同）——
 * 没有预期结果的「步骤」是操作说明，不是测试步骤。
 *
 * <p><strong>本表没有 {@code updated_at} / {@code updated_by}</strong>：
 * 整组替换的语义是「删旧插新」，行本身不会被更新。
 */
@Table(value = "test_case_step", schema = "project")
public class TestCaseStepEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户隔离第一维。 */
    private Long tenantId;

    /** 所属用例。 */
    private Long testCaseId;

    /** 步骤序号，从 1 连续（**由服务端重排**，忽略客户端传入值）。 */
    private Integer stepNo;

    /** 操作步骤，{@code NOT NULL}，≤ 2000 字符。 */
    private String action;

    /** 测试数据，可为 {@code null}，≤ 2000 字符。 */
    private String testData;

    /** 本步的预期结果，{@code NOT NULL}，≤ 2000 字符。 */
    private String expectedResult;

    private Instant createdAt;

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

    public Integer getStepNo() {
        return stepNo;
    }

    public void setStepNo(Integer stepNo) {
        this.stepNo = stepNo;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getTestData() {
        return testData;
    }

    public void setTestData(String testData) {
        this.testData = testData;
    }

    public String getExpectedResult() {
        return expectedResult;
    }

    public void setExpectedResult(String expectedResult) {
        this.expectedResult = expectedResult;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
