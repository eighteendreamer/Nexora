package com.nexora.iam.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 角色-菜单可见性持久化实体，对应 {@code core.iam_role_menu}。
 *
 * <p>关联键是 {@code menu_code} 而不是 {@code menu_id}（决策 D1）：菜单目录归 M04，
 * 按编码关联后菜单重建不会打断已有角色配置。刻意不建外键——跨模块外键会让
 * 两个模块的迁移互相牵制。
 */
@Table(value = "iam_role_menu", schema = "core")
public class RoleMenuEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Long tenantId;

    private Long roleId;

    private String menuCode;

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

    public Long getRoleId() {
        return roleId;
    }

    public void setRoleId(Long roleId) {
        this.roleId = roleId;
    }

    public String getMenuCode() {
        return menuCode;
    }

    public void setMenuCode(String menuCode) {
        this.menuCode = menuCode;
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
