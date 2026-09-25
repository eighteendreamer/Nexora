package com.nexora.audit.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.audit.adapter.output.persistence.InetTypeHandler;
import java.time.Instant;

/**
 * 审计记录持久化实体，对应 {@code audit.audit_log}。
 *
 * <p>列名由 MyBatis-Flex 的 camelToUnderline（默认开启）自动转换。
 *
 * <p><strong>没有 {@code updatedAt} / {@code updatedBy} / {@code createdBy}</strong>
 * ——这不是遗漏：不可变表带更新字段自相矛盾。「谁做的」已经在 {@code operator_id}。
 * 评审时若有人提议「补上审计字段保持一致性」，答案是「审计表本身就是那张审计字段」。
 *
 * <p><strong>{@code createdAt} 由数据库 {@code now()} 填充</strong>，因此写入时必须用
 * {@code insertSelective}（忽略 null 字段）而不是 {@code insert}——后者会把
 * {@code created_at = NULL} 显式写进去，直接撞 {@code NOT NULL}。
 *
 * <p><strong>{@code truncated} / {@code redacted} 是独立的两个布尔列</strong>，
 * 而领域层把它们包在 {@link com.nexora.audit.domain.model.AuditDetail} 里：
 * 列拆开是为了让「脱敏比例」这个安全指标可以用 SQL 直接聚合，
 * 不必解析 detail 文本。
 */
@Table(value = "audit_log", schema = "audit")
public class AuditLogEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 分区键。查询必须带它，否则扫描全部分区。 */
    private Instant occurredAt;

    private Instant createdAt;

    /** {@code 0} = 平台级。 */
    private Long tenantId;

    private String actorType;

    private String operatorId;

    private String action;

    private String resourceType;

    private String resourceId;

    private String result;

    private Boolean highRisk;

    private String detail;

    private Boolean truncated;

    private Boolean redacted;

    /**
     * {@code inet} 列，必须走 {@link InetTypeHandler}。
     *
     * <p>与 M04 的 {@code jsonb} 是同一类问题：默认的 {@code StringTypeHandler}
     * 用 {@code setString} 绑定参数，PostgreSQL 会把它声明为 {@code varchar}，
     * 而 {@code varchar} <strong>不能隐式转成 {@code inet}</strong>，
     * 插入直接报 {@code column "client_ip" is of type inet but expression is of type character varying}。
     */
    @Column(typeHandler = InetTypeHandler.class)
    private String clientIp;

    private String userAgent;

    private String traceId;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public void setOccurredAt(Instant occurredAt) {
        this.occurredAt = occurredAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public String getActorType() {
        return actorType;
    }

    public void setActorType(String actorType) {
        this.actorType = actorType;
    }

    public String getOperatorId() {
        return operatorId;
    }

    public void setOperatorId(String operatorId) {
        this.operatorId = operatorId;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getResourceType() {
        return resourceType;
    }

    public void setResourceType(String resourceType) {
        this.resourceType = resourceType;
    }

    public String getResourceId() {
        return resourceId;
    }

    public void setResourceId(String resourceId) {
        this.resourceId = resourceId;
    }

    public String getResult() {
        return result;
    }

    public void setResult(String result) {
        this.result = result;
    }

    public Boolean getHighRisk() {
        return highRisk;
    }

    public void setHighRisk(Boolean highRisk) {
        this.highRisk = highRisk;
    }

    public String getDetail() {
        return detail;
    }

    public void setDetail(String detail) {
        this.detail = detail;
    }

    public Boolean getTruncated() {
        return truncated;
    }

    public void setTruncated(Boolean truncated) {
        this.truncated = truncated;
    }

    public Boolean getRedacted() {
        return redacted;
    }

    public void setRedacted(Boolean redacted) {
        this.redacted = redacted;
    }

    public String getClientIp() {
        return clientIp;
    }

    public void setClientIp(String clientIp) {
        this.clientIp = clientIp;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public void setUserAgent(String userAgent) {
        this.userAgent = userAgent;
    }

    public String getTraceId() {
        return traceId;
    }

    public void setTraceId(String traceId) {
        this.traceId = traceId;
    }
}
