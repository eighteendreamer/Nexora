package com.nexora.server.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Table;

/**
 * 服务器 ↔ 标签关联实体，对应 {@code infra.server_tag_link}（{@code V1000}）。
 *
 * <p>⚠️ <strong>复合主键 {@code (server_id, tag_id)}，没有 {@code id} 列</strong> ——
 * 因此<strong>不能</strong>用 {@code @Id(keyType = KeyType.Auto)}。
 *
 * <p>⚠️ <strong>有 {@code tenantId}</strong>（库层为复合外键所需）——
 * 它与 {@code server} / {@code tag} 的租户必须一致，由复合外键保证。
 */
@Table(value = "server_tag_link", schema = "infra")
public class ServerTagLinkEntity {

    /** 租户标识。 */
    private Long tenantId;

    /** 服务器标识。 */
    private Long serverId;

    /** 标签标识。 */
    private Long tagId;

    /**
     * 取租户标识。
     *
     * @return 租户标识
     */
    public Long getTenantId() {
        return tenantId;
    }

    /**
     * 设租户标识。
     *
     * @param tenantId 租户标识
     */
    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    /**
     * 取服务器标识。
     *
     * @return 服务器标识
     */
    public Long getServerId() {
        return serverId;
    }

    /**
     * 设服务器标识。
     *
     * @param serverId 服务器标识
     */
    public void setServerId(Long serverId) {
        this.serverId = serverId;
    }

    /**
     * 取标签标识。
     *
     * @return 标签标识
     */
    public Long getTagId() {
        return tagId;
    }

    /**
     * 设标签标识。
     *
     * @param tagId 标签标识
     */
    public void setTagId(Long tagId) {
        this.tagId = tagId;
    }
}
