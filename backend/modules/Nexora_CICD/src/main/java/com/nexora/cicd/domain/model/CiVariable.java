package com.nexora.cicd.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;

/**
 * 变量（配置记录 —— {@code 02-domain-model.md} §五；明文，可回显）。
 *
 * <p>作用域二选一：{@code pipelineId = null} = **租户级**；非空 = **pipeline 级**。
 * 库层同源：{@code uk_ci_variable_key (tenant_id, COALESCE(pipeline_id, 0), variable_key)}
 * ——⚠️ **同键同作用域唯一**（跨作用域可同名；pipeline 级**覆盖**租户级——注入时的解析优先级）。
 *
 * <p>「同键的 variable 与 secret 不能并存」是**应用层**校验（跨两表——
 * {@code CI_SECRET_KEY_CONFLICT}；库层表达不了）。
 */
public class CiVariable {

    private Long id;

    private final long tenantId;

    /** 作用域（{@code null} = 租户级；创建后不可改——改作用域 = 删建）。 */
    private final Long pipelineId;

    private final VariableKey key;

    private VariableValue value;

    private long version;

    private final Instant createdAt;

    private final String createdBy;

    private Instant updatedAt;

    private String updatedBy;

    /**
     * 新建变量。
     *
     * @param tenantId   租户
     * @param pipelineId 作用域（{@code null} = 租户级）
     * @param key        键名
     * @param value      值（明文）
     * @param operator   操作者
     * @param now        时间
     */
    public CiVariable(
            long tenantId, Long pipelineId, VariableKey key, VariableValue value,
            String operator, Instant now) {
        this.id = null;
        this.tenantId = tenantId;
        this.pipelineId = requireScope(pipelineId);
        this.key = require(key, "变量键名");
        this.value = require(value, "变量值");
        this.version = 0;
        this.createdAt = now;
        this.createdBy = operator;
        this.updatedAt = now;
        this.updatedBy = operator;
    }

    /**
     * 从持久层恢复（仓储专用）。
     *
     * @param id        主键
     * @param tenantId  租户
     * @param pipelineId 作用域（可空）
     * @param key       键名
     * @param value     值
     * @param version   版本
     * @param createdAt 创建时间
     * @param createdBy 创建人
     * @param updatedAt 更新时间
     * @param updatedBy 更新人
     * @return 变量
     */
    public static CiVariable restore(
            Long id, long tenantId, Long pipelineId, VariableKey key, VariableValue value,
            long version, Instant createdAt, String createdBy, Instant updatedAt, String updatedBy) {
        CiVariable variable = new CiVariable(tenantId, pipelineId, key, value, createdBy, createdAt);
        variable.id = id;
        variable.version = version;
        variable.updatedAt = updatedAt;
        variable.updatedBy = updatedBy;
        return variable;
    }

    /**
     * 写入新值（upsert 的「已存在」分支——{@code 04} 端点 19 的更新语义）。
     *
     * @param newValue 新值
     * @param operator 操作者
     * @param now      时间
     */
    public void updateValue(VariableValue newValue, String operator, Instant now) {
        this.value = require(newValue, "变量值");
        this.updatedAt = now;
        this.updatedBy = operator;
    }

    public Long id() {
        return id;
    }

    public long tenantId() {
        return tenantId;
    }

    public Long pipelineId() {
        return pipelineId;
    }

    public VariableKey key() {
        return key;
    }

    public VariableValue value() {
        return value;
    }

    public long version() {
        return version;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public String createdBy() {
        return createdBy;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public String updatedBy() {
        return updatedBy;
    }

    private static Long requireScope(Long pipelineId) {
        if (pipelineId != null && pipelineId <= 0) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "作用域流水线标识非法");
        }
        return pipelineId;
    }

    private static <T> T require(T value, String field) {
        if (value == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, field + "不能为空");
        }
        return value;
    }
}
