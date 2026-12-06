package com.nexora.database.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.database.domain.DatabaseErrorCode;
import java.time.Instant;

/**
 * 数据库连接（聚合根，{@code 02} §三）。
 *
 * <p>回答「**去哪儿**」：主机 / 端口 / 库 / 参数；回答「**以谁的身份**」的凭据是
 * 独立聚合（{@link DatabaseCredential}，1:1——库层两侧唯一索引互为防呆）。
 *
 * <h2>⚠️ 状态机（{@code 02} §3.4）</h2>
 * <p>{@code ENABLED ⇄ DISABLED}（启停**幂等**：重复 disable/enable 是 no-op，
 * 不 touch、不涨版本）+ 软删（终态——任何写行为拒，抛 404 语义的异常）。
 *
 * <h2>⚠️ 版本递增不在这里</h2>
 * <p>乐观锁的版本递增**只在仓储一处**（新版本 = 期望版本 + 1）——
 * M08 的 O-36 教训：「适配器与聚合各递增一次」会得到
 * 「库里的 version 是 1、接口响应里的是 0」（{@code ServerRepositoryImpl} 的注释逐字）。
 */
public class DatabaseConnection {

    /** 未持久化的新对象。 */
    private Long id;

    private final long tenantId;

    private ConnectionName name;

    /** ⚠️ 创建后**不可变**（{@code 02} §3.3）；请求改它 → 400（不静默忽略）。 */
    private final DatabaseKind kind;

    private HostName host;

    private PortNumber port;

    /** 默认库（可空：PG 留空 = 连默认库；执行 scope 见 {@code 02} §6.1）。 */
    private DatabaseName databaseName;

    private ConnectionParams params;

    /** 信息性引用（哪台机器上）；归属由应用层经 M10 校验。 */
    private Long serverId;

    /** 可选所属项目引用（软引用 Nexora_Project）。 */
    private Long projectId;

    /** 凭据引用（1:1，非空——创建必须同事务先建凭据）。 */
    private long credentialId;

    private ConnectionStatus status;

    private long version;

    private final Instant createdAt;

    private final String createdBy;

    private Instant updatedAt;

    private String updatedBy;

    /** 软删时间（{@code null} = 未删除；部分唯一索引依赖它释放名字）。 */
    private Instant deletedAt;

    /**
     * 新建连接（{@code ENABLED}、version 0、未删除）。
     *
     * @param tenantId     租户
     * @param name         名称
     * @param kind         家族（不可变）
     * @param host         主机
     * @param port         端口
     * @param databaseName 默认库（可空）
     * @param params       连接参数（白名单）
     * @param serverId     服务器引用（可空）
     * @param credentialId 凭据引用
     * @param operator     操作者
     * @param now          时间
     */
    public DatabaseConnection(
            long tenantId,
            ConnectionName name,
            DatabaseKind kind,
            HostName host,
            PortNumber port,
            DatabaseName databaseName,
            ConnectionParams params,
            Long serverId,
            long credentialId,
            String operator,
            Instant now) {
        this(
                tenantId, name, kind, host, port, databaseName, params,
                serverId, null, credentialId, operator, now);
    }

    /** 新建连接（含可选所属项目引用）。 */
    public DatabaseConnection(
            long tenantId,
            ConnectionName name,
            DatabaseKind kind,
            HostName host,
            PortNumber port,
            DatabaseName databaseName,
            ConnectionParams params,
            Long serverId,
            Long projectId,
            long credentialId,
            String operator,
            Instant now) {
        this.id = null;
        this.tenantId = TenantContext.requireBusinessId(tenantId);
        this.name = requireName(name);
        this.kind = requireKind(kind);
        this.host = requireHost(host);
        this.port = requirePort(port);
        this.databaseName = databaseName;
        this.params = params == null ? ConnectionParams.empty() : params;
        this.serverId = requireServerId(serverId);
        this.projectId = requireProjectId(projectId);
        this.credentialId = requireCredentialId(credentialId);
        this.status = ConnectionStatus.ENABLED;
        this.version = 0;
        this.createdAt = now;
        this.createdBy = operator;
        this.updatedAt = now;
        this.updatedBy = operator;
        this.deletedAt = null;
    }

    /** 从持久层恢复（兼容旧签名）。 */
    public static DatabaseConnection restore(
            Long id,
            long tenantId,
            ConnectionName name,
            DatabaseKind kind,
            HostName host,
            PortNumber port,
            DatabaseName databaseName,
            ConnectionParams params,
            Long serverId,
            long credentialId,
            ConnectionStatus status,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy,
            Instant deletedAt) {
        return restore(
                id, tenantId, name, kind, host, port, databaseName, params, serverId, null,
                credentialId, status, version, createdAt, createdBy, updatedAt, updatedBy, deletedAt);
    }

    /** 从持久层恢复（含所属项目引用）。 */
    public static DatabaseConnection restore(
            Long id,
            long tenantId,
            ConnectionName name,
            DatabaseKind kind,
            HostName host,
            PortNumber port,
            DatabaseName databaseName,
            ConnectionParams params,
            Long serverId,
            Long projectId,
            long credentialId,
            ConnectionStatus status,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy,
            Instant deletedAt) {
        DatabaseConnection connection = new DatabaseConnection(
                tenantId, name, kind, host, port, databaseName, params, serverId, projectId,
                credentialId, createdBy, createdAt);
        connection.id = id;
        connection.status = status;
        connection.version = version;
        connection.updatedAt = updatedAt;
        connection.updatedBy = updatedBy;
        connection.deletedAt = deletedAt;
        return connection;
    }

    // ────────────────────────── 行为 ──────────────────────────

    /**
     * 改名。
     *
     * @param newName  新名称
     * @param operator 操作者
     * @param now      时间
     */
    public void rename(ConnectionName newName, String operator, Instant now) {
        requireNotDeleted();
        this.name = requireName(newName);
        touch(operator, now);
    }

    /**
     * 改主机与端口。
     *
     * @param newHost  新主机
     * @param newPort  新端口
     * @param operator 操作者
     * @param now      时间
     */
    public void changeHost(HostName newHost, PortNumber newPort, String operator, Instant now) {
        requireNotDeleted();
        this.host = requireHost(newHost);
        this.port = requirePort(newPort);
        touch(operator, now);
    }

    /**
     * 改默认库（{@code null} = 清空/不指定）。
     *
     * @param newDatabaseName 新库名（可空）
     * @param operator        操作者
     * @param now             时间
     */
    public void changeDatabase(DatabaseName newDatabaseName, String operator, Instant now) {
        requireNotDeleted();
        this.databaseName = newDatabaseName;
        touch(operator, now);
    }

    /**
     * 改连接参数。
     *
     * @param newParams 新参数
     * @param operator  操作者
     * @param now       时间
     */
    public void changeParams(ConnectionParams newParams, String operator, Instant now) {
        requireNotDeleted();
        this.params = newParams == null ? ConnectionParams.empty() : newParams;
        touch(operator, now);
    }

    /**
     * 绑定服务器引用。
     *
     * @param newServerId 服务器标识
     * @param operator    操作者
     * @param now         时间
     */
    public void bindServer(long newServerId, String operator, Instant now) {
        requireNotDeleted();
        this.serverId = requireServerId(newServerId);
        touch(operator, now);
    }

    /**
     * 解绑服务器引用。
     *
     * @param operator 操作者
     * @param now      时间
     */
    public void unbindServer(String operator, Instant now) {
        requireNotDeleted();
        this.serverId = null;
        touch(operator, now);
    }

    /** 绑定所属项目引用。 */
    public void bindProject(long newProjectId, String operator, Instant now) {
        requireNotDeleted();
        this.projectId = requireProjectId(newProjectId);
        touch(operator, now);
    }

    /** 解绑所属项目引用。 */
    public void unbindProject(String operator, Instant now) {
        requireNotDeleted();
        this.projectId = null;
        touch(operator, now);
    }

    /**
     * 停用（**幂等**：已停用则 no-op——不 touch、不涨版本，{@code 02} §3.4）。
     *
     * @param operator 操作者
     * @param now      时间
     */
    public void disable(String operator, Instant now) {
        requireNotDeleted();
        if (status == ConnectionStatus.DISABLED) {
            return;
        }
        this.status = ConnectionStatus.DISABLED;
        touch(operator, now);
    }

    /**
     * 启用（**幂等**：已启用则 no-op）。
     *
     * @param operator 操作者
     * @param now      时间
     */
    public void enable(String operator, Instant now) {
        requireNotDeleted();
        if (status == ConnectionStatus.ENABLED) {
            return;
        }
        this.status = ConnectionStatus.ENABLED;
        touch(operator, now);
    }

    /**
     * 软删（**幂等**：已删则 no-op）。软删后一切写行为拒（{@link #requireNotDeleted()}）。
     *
     * @param at 删除时间
     */
    public void softDelete(Instant at) {
        if (deletedAt != null) {
            return;
        }
        this.deletedAt = at == null ? Instant.now() : at;
        this.updatedAt = this.deletedAt;
    }

    /** 是否已软删。 */
    public boolean isDeleted() {
        return deletedAt != null;
    }

    /** 是否启用（可执行查询）。 */
    public boolean isEnabled() {
        return status == ConnectionStatus.ENABLED && !isDeleted();
    }

    // ────────────────────────── 内部 ──────────────────────────

    /** 软删后一切写行为拒（404 语义——「不存在」比「已删除」少一个外泄面）。 */
    private void requireNotDeleted() {
        if (isDeleted()) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_CONNECTION_NOT_FOUND, "数据库连接不存在");
        }
    }

    private void touch(String operator, Instant now) {
        this.updatedAt = now;
        this.updatedBy = operator;
    }

    private static ConnectionName requireName(ConnectionName name) {
        if (name == null) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID, "连接名称不能为空");
        }
        return name;
    }

    private static DatabaseKind requireKind(DatabaseKind kind) {
        if (kind == null) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_CONNECTION_KIND_IMMUTABLE, "连接类型不能为空");
        }
        return kind;
    }

    private static HostName requireHost(HostName host) {
        if (host == null) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID, "主机名不能为空");
        }
        return host;
    }

    private static PortNumber requirePort(PortNumber port) {
        if (port == null) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID, "端口不能为空");
        }
        return port;
    }

    private static Long requireServerId(Long serverId) {
        if (serverId != null && serverId <= 0) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID, "服务器标识非法");
        }
        return serverId;
    }

    private static Long requireProjectId(Long projectId) {
        if (projectId != null && projectId <= 0) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID, "所属项目标识非法");
        }
        return projectId;
    }

    private static long requireCredentialId(long credentialId) {
        if (credentialId <= 0) {
            throw new NexoraException(DatabaseErrorCode.DATABASE_CREDENTIAL_REQUIRED, "连接必须绑定凭据");
        }
        return credentialId;
    }

    // ────────────────────────── 读取 ──────────────────────────

    /** @return 主键（未持久化为 null） */
    public Long id() {
        return id;
    }

    /** @return 租户 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 名称 */
    public ConnectionName name() {
        return name;
    }

    /** @return 家族 */
    public DatabaseKind kind() {
        return kind;
    }

    /** @return 主机 */
    public HostName host() {
        return host;
    }

    /** @return 端口 */
    public PortNumber port() {
        return port;
    }

    /** @return 默认库（可空） */
    public DatabaseName databaseName() {
        return databaseName;
    }

    /** @return 连接参数 */
    public ConnectionParams params() {
        return params;
    }

    /** @return 服务器引用（可空） */
    public Long serverId() {
        return serverId;
    }

    /** @return 所属项目引用（可空） */
    public Long projectId() {
        return projectId;
    }

    /** @return 凭据引用 */
    public long credentialId() {
        return credentialId;
    }

    /** @return 状态 */
    public ConnectionStatus status() {
        return status;
    }

    /** @return 版本（乐观锁；递增在仓储一处） */
    public long version() {
        return version;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 创建人 */
    public String createdBy() {
        return createdBy;
    }

    /** @return 更新时间 */
    public Instant updatedAt() {
        return updatedAt;
    }

    /** @return 更新人 */
    public String updatedBy() {
        return updatedBy;
    }

    /** @return 软删时间（可空） */
    public Instant deletedAt() {
        return deletedAt;
    }
}
