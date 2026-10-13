package com.nexora.database.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.domain.DatabaseErrorCode;
import com.nexora.database.domain.model.DatabaseConnection;
import com.nexora.database.domain.model.DatabaseCredential;
import com.nexora.database.domain.repository.DatabaseConnectionRepository;
import com.nexora.database.domain.repository.DatabaseCredentialRepository;
import org.springframework.stereotype.Component;

/**
 * 数据库模块写操作的公共动作载体 —— 照 M10 的 {@code ServerWriteSupport} /
 * M13 的 {@code LogWriteSupport}。
 *
 * <h2>⚠️ 乐观锁冲突只有一处翻译</h2>
 * <p>仓储的 {@code updateWithVersion} 空返回 → {@link #concurrent()}（409
 * {@code DATABASE_VERSION_CONFLICT}）——避免「有的服务翻成 409、有的当成 404」。
 *
 * <h2>⚠️ 本模块<b>没有</b>领域事件（发 0 个 —— {@code 06} 事件契约）</h2>
 * <p>因此这里只有「持久化 + 审计」，<strong>没有 {@code publish}</strong> ——
 * 订阅方逐条核过，一个都不成立（发一个没人听的事件会固定一个没有需求的方向）。
 */
@Component("databaseWriteSupport")
public class DatabaseWriteSupport {

    /** 审计资源类型（审计检索与合规核对的主维度）。 */
    public static final String RESOURCE_TYPE = "database";

    private final DatabaseConnectionRepository connectionRepository;

    private final DatabaseCredentialRepository credentialRepository;

    private final AuditEventPublisher auditPublisher;

    /**
     * 构造。
     *
     * @param connectionRepository 连接仓储
     * @param credentialRepository 凭据仓储
     * @param auditPublisher       审计发布器
     */
    public DatabaseWriteSupport(
            DatabaseConnectionRepository connectionRepository,
            DatabaseCredentialRepository credentialRepository,
            AuditEventPublisher auditPublisher) {
        this.connectionRepository = connectionRepository;
        this.credentialRepository = credentialRepository;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 乐观锁更新连接。
     *
     * @param connection 连接（{@code version} = 期望旧版本）
     * @return 落库后的连接
     * @throws NexoraException 版本冲突（409）
     */
    public DatabaseConnection updateConnection(DatabaseConnection connection) {
        return connectionRepository.updateWithVersion(connection).orElseThrow(DatabaseWriteSupport::concurrent);
    }

    /**
     * 乐观锁更新凭据（轮换）。
     *
     * @param credential 凭据（{@code version} = 期望旧版本）
     * @return 落库后的凭据
     * @throws NexoraException 版本冲突（409）
     */
    public DatabaseCredential updateCredential(DatabaseCredential credential) {
        return credentialRepository.updateWithVersion(credential).orElseThrow(DatabaseWriteSupport::concurrent);
    }

    /**
     * 写一条审计。
     *
     * @param resourceId 资源标识（连接的 id）
     * @param action     审计动作名
     * @param highRisk   是否高危
     * @param detail     明细（⚠️ **不得含 SQL 原文 / 凭据 / 密文** —— 只写连接名、目标库、行数、耗时、规则号）
     */
    public void audit(long resourceId, String action, boolean highRisk, String detail) {
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, action, String.valueOf(resourceId), highRisk, detail);
    }

    /**
     * 乐观锁冲突异常（409）。
     *
     * @return 异常
     */
    public static NexoraException concurrent() {
        return new NexoraException(
                DatabaseErrorCode.DATABASE_VERSION_CONFLICT, "记录已被他人修改，请刷新后重试");
    }
}
