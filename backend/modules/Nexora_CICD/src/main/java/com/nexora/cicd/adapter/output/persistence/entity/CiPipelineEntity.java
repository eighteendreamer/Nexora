package com.nexora.cicd.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/**
 * 流水线持久化实体，对应 {@code devops.ci_pipeline}（{@code V1400}）。
 *
 * <p>⚠️⚠️ <strong>两个 jsonb 列</strong>（{@code parsed_json} / {@code triggers}）必须走
 * {@link JsonbStringTypeHandler} —— MyBatis 默认的 {@code StringTypeHandler} 用
 * {@code setString} 绑定，PostgreSQL 会把它声明为 {@code varchar}，而 {@code varchar}
 * <strong>不能隐式转成 {@code jsonb}</strong>，插入/查询直接失败（M04/M10 的既有教训）。
 * <p>⚠️ jsonb 的**字符串 ↔ 领域对象**转换在仓储实现里经 {@code JsonMapper}
 * （{@code PipelineDefinition} / {@code PipelineTriggers} 的序列化形状有各自的
 * {@code @JsonValue} 声明——见 {@code CronExpression}）。
 */
@Table(value = "ci_pipeline", schema = "devops")
public class CiPipelineEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 归属仓库 */
    private Long repositoryId;

    /** 名称（仓库内唯一，软删后释放） */
    private String name;

    /** YAML 原文（≤ 64 KB 字节——库层 CHECK） */
    private String yamlText;

    /** 解析快照（jsonb —— 必须走 JsonbStringTypeHandler） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String parsedJson;

    /** 修订号（每次保存 +1） */
    private Integer revisionNo;

    /** 触发配置（jsonb —— 必须走 JsonbStringTypeHandler） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String triggers;

    /** 执行目标（= M10 服务器） */
    private Long runnerServerId;

    /** 所属项目标识（可空） */
    private Long projectId;

    /** 启用态 */
    private Boolean enabled;

    /** 乐观锁版本 */
    private Long version;

    /** 创建人 */
    private String createdBy;

    /** 创建时间 */
    private Instant createdAt;

    /** 更新人 */
    private String updatedBy;

    /** 更新时间 */
    private Instant updatedAt;

    /** 软删时间（可空） */
    private Instant deletedAt;

    /** @return 标识 */
    public Long getId() {
        return id;
    }

    /** @param id 标识 */
    public void setId(Long id) {
        this.id = id;
    }

    /** @return 租户 */
    public Long getTenantId() {
        return tenantId;
    }

    /** @param tenantId 租户 */
    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    /** @return 归属仓库 */
    public Long getRepositoryId() {
        return repositoryId;
    }

    /** @param repositoryId 归属仓库 */
    public void setRepositoryId(Long repositoryId) {
        this.repositoryId = repositoryId;
    }

    /** @return 名称 */
    public String getName() {
        return name;
    }

    /** @param name 名称 */
    public void setName(String name) {
        this.name = name;
    }

    /** @return YAML 原文 */
    public String getYamlText() {
        return yamlText;
    }

    /** @param yamlText YAML 原文 */
    public void setYamlText(String yamlText) {
        this.yamlText = yamlText;
    }

    /** @return 解析快照（JSON） */
    public String getParsedJson() {
        return parsedJson;
    }

    /** @param parsedJson 解析快照（JSON） */
    public void setParsedJson(String parsedJson) {
        this.parsedJson = parsedJson;
    }

    /** @return 修订号 */
    public Integer getRevisionNo() {
        return revisionNo;
    }

    /** @param revisionNo 修订号 */
    public void setRevisionNo(Integer revisionNo) {
        this.revisionNo = revisionNo;
    }

    /** @return 触发配置（JSON） */
    public String getTriggers() {
        return triggers;
    }

    /** @param triggers 触发配置（JSON） */
    public void setTriggers(String triggers) {
        this.triggers = triggers;
    }

    /** @return 执行目标 */
    public Long getRunnerServerId() {
        return runnerServerId;
    }

    /** @param runnerServerId 执行目标 */
    public void setRunnerServerId(Long runnerServerId) {
        this.runnerServerId = runnerServerId;
    }

    public Long getProjectId() {
        return projectId;
    }

    public void setProjectId(Long projectId) {
        this.projectId = projectId;
    }

    /** @return 启用态 */
    public Boolean getEnabled() {
        return enabled;
    }

    /** @param enabled 启用态 */
    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    /** @return 版本 */
    public Long getVersion() {
        return version;
    }

    /** @param version 版本 */
    public void setVersion(Long version) {
        this.version = version;
    }

    /** @return 创建人 */
    public String getCreatedBy() {
        return createdBy;
    }

    /** @param createdBy 创建人 */
    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    /** @return 创建时间 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 创建时间 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    /** @return 更新人 */
    public String getUpdatedBy() {
        return updatedBy;
    }

    /** @param updatedBy 更新人 */
    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }

    /** @return 更新时间 */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** @param updatedAt 更新时间 */
    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    /** @return 软删时间 */
    public Instant getDeletedAt() {
        return deletedAt;
    }

    /** @param deletedAt 软删时间 */
    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }
}
