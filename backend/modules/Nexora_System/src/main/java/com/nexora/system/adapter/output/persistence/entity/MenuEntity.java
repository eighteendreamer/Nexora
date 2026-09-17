package com.nexora.system.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 菜单持久化实体，对应 {@code core.sys_menu}。
 *
 * <p>列名由 MyBatis-Flex 的 camelToUnderline（默认开启）自动转换，仅在需要特殊语义时显式标注。
 *
 * <p><strong>不带 {@code tenant_id}</strong>：菜单是平台级元数据（实施文档 §14），
 * 随发布更新、所有租户共用一份。
 */
@Table(value = "sys_menu", schema = "core")
public class MenuEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Long parentId;

    /** 跨模块引用的稳定标识，M03 的角色-菜单关联按它建立。 */
    private String code;

    private String name;

    /** {@code DIRECTORY} / {@code MENU} / {@code BUTTON}，由数据库 CHECK 约束限定。 */
    private String type;

    private String path;

    private String icon;

    private String i18nKey;

    /** 绑定的权限点。目录类为空，且刻意不建跨模块外键。 */
    private String permissionCode;

    private Integer sortOrder;

    /** 是否在侧栏显示。隐藏不等于禁止——隐藏菜单仍可路由直达（决策 D16）。 */
    private Boolean visible;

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

    public Long getParentId() {
        return parentId;
    }

    public void setParentId(Long parentId) {
        this.parentId = parentId;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public String getIcon() {
        return icon;
    }

    public void setIcon(String icon) {
        this.icon = icon;
    }

    public String getI18nKey() {
        return i18nKey;
    }

    public void setI18nKey(String i18nKey) {
        this.i18nKey = i18nKey;
    }

    public String getPermissionCode() {
        return permissionCode;
    }

    public void setPermissionCode(String permissionCode) {
        this.permissionCode = permissionCode;
    }

    public Integer getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(Integer sortOrder) {
        this.sortOrder = sortOrder;
    }

    public Boolean getVisible() {
        return visible;
    }

    public void setVisible(Boolean visible) {
        this.visible = visible;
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
