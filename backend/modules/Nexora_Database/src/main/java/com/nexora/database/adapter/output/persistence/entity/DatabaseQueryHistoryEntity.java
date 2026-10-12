package com.nexora.database.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 查询历史持久化实体，对应 {@code infra.database_query_history}（{@code V1700}）。
 *
 * <p>⚠️ <strong>append-only</strong>：本实体的仓储**没有任何 update 路径**
 * （{@code 02} §5.3 —— `09` 有架构测试断言仓储接口不存在 update/delete-by-id 方法）。
 */
@Table(value = "database_query_history", schema = "infra")
public class DatabaseQueryHistoryEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 连接标识（软引用——连接软删后仍有效） */
    private Long connectionId;

    /** 连接名快照（写入时刻） */
    private String connectionName;

    /** 用户标识 */
    private Long userId;

    /** 用户名快照 */
    private String username;

    /** 库名快照（可空） */
    private String databaseName;

    /** SQL 原文 */
    private String sqlText;

    /** 状态（五态） */
    private String status;

    /** 命中的检查器规则号（仅 REJECTED） */
    private String violationRule;

    /** 返回行数（成功族） */
    private Integer rowCount;

    /** 耗时毫秒 */
    private Long elapsedMillis;

    /** 时间 */
    private Instant createdAt;

    /** @return 标识 */
    public Long getId() {
        return id;
    }

    /** @param id 标识 */
    public void setId(Long id) {
        this.id = id;
    }

    /** @return 租户标识 */
    public Long getTenantId() {
        return tenantId;
    }

    /** @param tenantId 租户标识 */
    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    /** @return 连接标识 */
    public Long getConnectionId() {
        return connectionId;
    }

    /** @param connectionId 连接标识 */
    public void setConnectionId(Long connectionId) {
        this.connectionId = connectionId;
    }

    /** @return 连接名快照 */
    public String getConnectionName() {
        return connectionName;
    }

    /** @param connectionName 连接名快照 */
    public void setConnectionName(String connectionName) {
        this.connectionName = connectionName;
    }

    /** @return 用户标识 */
    public Long getUserId() {
        return userId;
    }

    /** @param userId 用户标识 */
    public void setUserId(Long userId) {
        this.userId = userId;
    }

    /** @return 用户名快照 */
    public String getUsername() {
        return username;
    }

    /** @param username 用户名快照 */
    public void setUsername(String username) {
        this.username = username;
    }

    /** @return 库名快照 */
    public String getDatabaseName() {
        return databaseName;
    }

    /** @param databaseName 库名快照 */
    public void setDatabaseName(String databaseName) {
        this.databaseName = databaseName;
    }

    /** @return SQL 原文 */
    public String getSqlText() {
        return sqlText;
    }

    /** @param sqlText SQL 原文 */
    public void setSqlText(String sqlText) {
        this.sqlText = sqlText;
    }

    /** @return 状态 */
    public String getStatus() {
        return status;
    }

    /** @param status 状态 */
    public void setStatus(String status) {
        this.status = status;
    }

    /** @return 规则号 */
    public String getViolationRule() {
        return violationRule;
    }

    /** @param violationRule 规则号 */
    public void setViolationRule(String violationRule) {
        this.violationRule = violationRule;
    }

    /** @return 行数 */
    public Integer getRowCount() {
        return rowCount;
    }

    /** @param rowCount 行数 */
    public void setRowCount(Integer rowCount) {
        this.rowCount = rowCount;
    }

    /** @return 耗时毫秒 */
    public Long getElapsedMillis() {
        return elapsedMillis;
    }

    /** @param elapsedMillis 耗时毫秒 */
    public void setElapsedMillis(Long elapsedMillis) {
        this.elapsedMillis = elapsedMillis;
    }

    /** @return 时间 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 时间 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
