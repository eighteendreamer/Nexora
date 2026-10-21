package com.nexora.plugin.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 扩展点（{@code platform.plugin_extension_point} —— 只读目录）。
 *
 * <p>⚠️ 主键是 **code 字符串**（不是自增 id）：它是对外契约的一部分（{@code payment.provider}）。
 */
@Table(value = "plugin_extension_point", schema = "platform")
public class PluginExtensionPointEntity {

    /** 编码（主键） */
    @Id(keyType = KeyType.None)
    private String code;

    /** 名称 */
    private String name;

    /** 说明 */
    private String description;

    /** 是否内置 */
    private Boolean builtin;

    /** 创建 */
    private Instant createdAt;

    /** @return 编码 */
    public String getCode() {
        return code;
    }

    /** @param code 编码 */
    public void setCode(String code) {
        this.code = code;
    }

    /** @return 名称 */
    public String getName() {
        return name;
    }

    /** @param name 名称 */
    public void setName(String name) {
        this.name = name;
    }

    /** @return 说明 */
    public String getDescription() {
        return description;
    }

    /** @param description 说明 */
    public void setDescription(String description) {
        this.description = description;
    }

    /** @return 是否内置 */
    public Boolean getBuiltin() {
        return builtin;
    }

    /** @param builtin 是否内置 */
    public void setBuiltin(Boolean builtin) {
        this.builtin = builtin;
    }

    /** @return 创建 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 创建 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
