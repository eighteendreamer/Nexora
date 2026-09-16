package com.nexora.iam.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 权限点持久化实体，对应 {@code core.iam_permission}。
 *
 * <p><strong>主键是业务编码</strong>（{@code varchar(96)}），因此 {@code @Id}
 * 使用默认的 {@code KeyType.None}：插入时由业务层给出编码，数据库不生成。
 *
 * <p>本表<strong>不带 {@code tenant_id}</strong>：权限点是平台级元数据
 * （决策 D3、D19）。
 */
@Table(value = "iam_permission", schema = "core")
public class PermissionEntity {

    @Id
    private String code;

    private String resource;

    private String action;

    private String description;

    private Boolean highRisk;

    private Instant createdAt;

    private Instant updatedAt;

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getResource() {
        return resource;
    }

    public void setResource(String resource) {
        this.resource = resource;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Boolean getHighRisk() {
        return highRisk;
    }

    public void setHighRisk(Boolean highRisk) {
        this.highRisk = highRisk;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
