package com.nexora.testcase.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 用例外部链接持久化实体，对应 {@code project.test_case_link}
 * （{@code V903__test_case_collaboration.sql}）。
 *
 * <p>⚠️ <strong>本表的语义是「用例的外部链接」，不是「需求 / 任务关联」</strong>：
 * 需求关联 = {@code test_case.requirement_id}（单值可空外键），
 * 任务关联 = {@code test_case.task_id}（单值可空外键）。
 * 本表 = 指向<strong>外部 URL</strong>（脑图 / 设计稿 / 外部平台的用例页）的记录。
 *
 * <p><strong>{@code url} 的 scheme 约束是安全边界</strong>：库层
 * {@code ck_test_case_link_url_scheme}（{@code url ~ '^https?://'}）拦的是
 * {@code javascript:} 与 {@code data:} 这类会被前端渲染成可点链接的 scheme——
 * <strong>一个存储型 XSS 的入口</strong>。
 *
 * <p>⚠️ <strong>PostgreSQL 的 {@code ~} 是<u>区分大小写</u>的</strong>，
 * 而 RFC 3986 规定 scheme 不区分大小写。因此领域层的
 * {@code TestCaseLink.requireHttpUrl} 会把 scheme <strong>归一化为小写</strong>——
 * 若不归一化，用户粘贴 {@code HTTP://example.com} 会得到
 * 「数据库约束违反」的 500 而不是可读的 400。
 *
 * <p><strong>没有特殊类型列</strong>：本表没有 {@code jsonb}。
 */
@Table(value = "test_case_link", schema = "project")
public class TestCaseLinkEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户隔离第一维；库层 {@code ck_test_case_link_tenant_positive} 要求正数。 */
    private Long tenantId;

    /** 所属用例。 */
    private Long testCaseId;

    /** 标题，{@code NOT NULL} 且非空白，≤ 256 字符。 */
    private String title;

    /** 链接，{@code NOT NULL}，必须以 {@code http://} 或 {@code https://} 开头，≤ 2048 字符。 */
    private String url;

    /** 排序值。 */
    private Integer sortOrder;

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

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public Integer getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(Integer sortOrder) {
        this.sortOrder = sortOrder;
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
