package com.nexora.database.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.secret.SecretCipher;
import com.nexora.core.tenant.TenantContext;
import com.nexora.database.application.command.CreateConnectionCommand;
import com.nexora.database.application.command.UpdateConnectionCommand;
import com.nexora.database.domain.DatabaseErrorCode;
import com.nexora.database.domain.model.ConnectionName;
import com.nexora.database.domain.model.ConnectionParams;
import com.nexora.database.domain.model.ConnectionStatus;
import com.nexora.database.domain.model.CredentialUsername;
import com.nexora.database.domain.model.DatabaseConnection;
import com.nexora.database.domain.model.DatabaseCredential;
import com.nexora.database.domain.model.DatabaseName;
import com.nexora.database.domain.model.HostName;
import com.nexora.database.domain.model.PortNumber;
import com.nexora.database.domain.repository.DatabaseConnectionRepository;
import com.nexora.database.domain.repository.DatabaseCredentialRepository;
import com.nexora.server.api.ServerQueryFacade;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 连接写操作（{@code 04} 端点 2 / 3 / 4：新建 / 修改 / 软删，含凭据写入与轮换）。
 *
 * <h2>⚠️⚠️ 创建是「预取主键 → 先建凭据 → 建连接」三步（双引用创建环的解法）</h2>
 * <p>{@code connection.credential_id} 与 {@code credential.connection_id} 是
 * <strong>互相非空且都 > 0</strong> 的引用 —— 同一事务内谁先插入都拿不到对方的 ids。
 * 解法：先从序列<b>预取</b>连接主键（{@code nextval} 非事务性，回滚只浪费序号），
 * 于是「凭据先插」成立（{@code 03} §二 的口径：创建同事务先建凭据）：
 * <ol>
 *   <li>{@code reserveNextId()} —— 拿到连接 id；</li>
 *   <li>凭据（{@code connection_id} = 预取值）插入 —— 拿到凭据真实 id；</li>
 *   <li>连接（{@code credential_id} = 凭据真实 id，主键 = 预取值）插入。</li>
 * </ol>
 * 三步同一个 {@code @Transactional}：任一步失败两行都不存在（不存在「孤儿凭据」状态）。
 *
 * <h2>⚠️ 凭据字段「成对」规则（{@code 04} §3.3）</h2>
 * <p>修改时 {@code username} / {@code password} 要么都给要么都不给——
 * 只给其一 → 400（半对更新会产生「账号换了密码没换」这种<b>不报错的错</b>）。
 */
@Component("databaseConnectionCommandService")
public class ConnectionCommandService {

    private static final Logger log = LoggerFactory.getLogger(ConnectionCommandService.class);

    private final DatabaseConnectionRepository connectionRepository;

    private final DatabaseCredentialRepository credentialRepository;

    private final ConnectionQueryService queryService;

    private final DatabaseWriteSupport writeSupport;

    private final SecretCipher secretCipher;

    private final ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider;

    /**
     * 构造。
     *
     * @param connectionRepository      连接仓储
     * @param credentialRepository      凭据仓储
     * @param queryService              查询服务（404 语义的唯一实现）
     * @param writeSupport              写支持（乐观锁翻译 + 审计）
     * @param secretCipher              ⚠️ 平台唯一凭据加解密 bean（由 M10 声明 —— {@code 01} D107）
     * @param serverQueryFacadeProvider M10 服务器门面（serverId 归属校验；降级见内注释）
     */
    public ConnectionCommandService(
            DatabaseConnectionRepository connectionRepository,
            DatabaseCredentialRepository credentialRepository,
            ConnectionQueryService queryService,
            DatabaseWriteSupport writeSupport,
            SecretCipher secretCipher,
            ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider) {
        this.connectionRepository = connectionRepository;
        this.credentialRepository = credentialRepository;
        this.queryService = queryService;
        this.writeSupport = writeSupport;
        this.secretCipher = secretCipher;
        this.serverQueryFacadeProvider = serverQueryFacadeProvider;
    }

    /**
     * 新建连接（高危：决定平台去连哪个 {@code host:port}、用谁的凭据 —— {@code 05} §1.2）。
     *
     * @param tenantId 租户
     * @param command  命令
     * @param operator 操作者
     * @param now      当前时刻
     * @return 落库后的连接
     */
    @Transactional
    public DatabaseConnection create(
            long tenantId, CreateConnectionCommand command, String operator, Instant now) {
        TenantContext.requireBusinessId(tenantId);
        // ⚠️ 高危动作：缺 confirmed → 平台码 428（不是 400）。
        CommandSupport.requireConfirmed(command.confirmed(), "新建数据库连接（平台将用它连接目标库）");
        if (command.kind() == null) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID, "必须指定数据库类型");
        }
        if (command.port() == null) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CONNECTION_TARGET_INVALID, "必须指定端口");
        }
        // 值对象化（形状非法 → 逐字段的可读 400；值对象是唯一校验点）
        ConnectionName name = new ConnectionName(command.name());
        HostName host = new HostName(command.host());
        PortNumber port = new PortNumber(command.port());
        DatabaseName databaseName =
                command.databaseName() == null || command.databaseName().isBlank()
                        ? null
                        : new DatabaseName(command.databaseName());
        ConnectionParams params =
                command.params() == null ? ConnectionParams.empty() : new ConnectionParams(command.params());
        requireCredentialPair(command.username(), command.password(), true);

        // 重名预检（可读的 409；两个检查之间的竞态由仓储的 DuplicateKey 翻译兜底）
        if (connectionRepository.findByName(tenantId, name).isPresent()) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CONNECTION_NAME_DUPLICATE, "已存在同名数据库连接：" + name.value());
        }
        validateServer(tenantId, command.serverId());

        // ⚠️ 双引用创建环：预取主键 → 先建凭据 → 建连接（类注释三步）
        long connectionId = connectionRepository.reserveNextId();
        String encryptedSecret = secretCipher.encrypt(command.password());
        DatabaseCredential credential = new DatabaseCredential(
                tenantId,
                connectionId,
                new CredentialUsername(command.username()),
                encryptedSecret,
                secretCipher.currentKeyVersion(),
                operator,
                now);
        DatabaseCredential savedCredential = credentialRepository.insert(credential);

        DatabaseConnection connection = new DatabaseConnection(
                tenantId, name, command.kind(), host, port, databaseName, params,
                command.serverId(), command.projectId(), savedCredential.id(), operator, now);
        DatabaseConnection saved = connectionRepository.insertWithReservedId(connection, connectionId);

        writeSupport.audit(saved.id(), "database.connection.create", true,
                "新建数据库连接「" + saved.name().value() + "」（" + saved.kind()
                        + " " + saved.host().value() + ":" + saved.port().value() + "）");
        return saved;
    }

    /**
     * 修改连接（{@code null} = 不改；凭据成对给 = 轮换）。
     *
     * @param tenantId 租户
     * @param id       连接标识
     * @param command  命令
     * @param operator 操作者
     * @param now      当前时刻
     * @return 落库后的连接
     */
    @Transactional
    public DatabaseConnection update(
            long tenantId, long id, UpdateConnectionCommand command, String operator, Instant now) {
        DatabaseConnection connection = queryService.require(tenantId, id);
        // ⚠️ 先版本后确认（M10 delete 的注释逐字：顺序反了会让「拿着过期数据的人」
        //    先被要求确认一次，确认完再收到 409 —— 白确认一次）
        if (command.version() == null || command.version() != connection.version()) {
            throw DatabaseWriteSupport.concurrent();
        }
        CommandSupport.requireConfirmed(command.confirmed(), "修改数据库连接（决定平台连什么库、用谁的凭据）");
        // ⚠️ kind 不可变：显式拒绝，不是静默忽略（照 M12 的「类型不可变」先例）
        if (command.kind() != null && command.kind() != connection.kind()) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CONNECTION_KIND_IMMUTABLE,
                    "数据库类型不可修改（当前 " + connection.kind() + "，请求 " + command.kind()
                            + "）—— 请新建一条 " + command.kind() + " 连接并停用旧的");
        }
        // 改名查重（排除自己——软删行已被仓储过滤）
        if (command.name() != null) {
            connectionRepository
                    .findByName(tenantId, new ConnectionName(command.name()))
                    .filter(existing -> !existing.id().equals(connection.id()))
                    .ifPresent(existing -> {
                        throw new NexoraException(
                                DatabaseErrorCode.DATABASE_CONNECTION_NAME_DUPLICATE,
                                "已存在同名数据库连接：" + command.name());
                    });
        }

        // ── 逐字段应用（null = 不改；clearXxx = 清空）──
        if (command.name() != null) {
            connection.rename(new ConnectionName(command.name()), operator, now);
        }
        if (command.status() != null) {
            // 启停幂等由聚合保证（同态 no-op——不 touch、不涨版本）
            if (command.status() == ConnectionStatus.DISABLED) {
                connection.disable(operator, now);
            } else {
                connection.enable(operator, now);
            }
        }
        // ⚠️ 清空与给值冲突时 clear 优先（照 M10 的 updateProfile 处理）
        if (Boolean.TRUE.equals(command.clearDatabaseName())) {
            connection.changeDatabase(null, operator, now);
        } else if (command.databaseName() != null) {
            connection.changeDatabase(new DatabaseName(command.databaseName()), operator, now);
        }
        if (command.host() != null || command.port() != null) {
            // 各给各改、缺的用现值补齐（两个都最终落在同一次 changeHost）
            connection.changeHost(
                    new HostName(command.host() == null ? connection.host().value() : command.host()),
                    new PortNumber(command.port() == null ? connection.port().value() : command.port()),
                    operator, now);
        }
        if (command.params() != null) {
            // 整体替换（不是合并——「提交完整清单」语义，前端先 GET 再改）
            connection.changeParams(new ConnectionParams(command.params()), operator, now);
        }
        if (Boolean.TRUE.equals(command.clearServer())) {
            connection.unbindServer(operator, now);
        } else if (command.serverId() != null) {
            validateServer(tenantId, command.serverId());
            connection.bindServer(command.serverId(), operator, now);
        }
        if (Boolean.TRUE.equals(command.clearProject())) {
            connection.unbindProject(operator, now);
        } else if (command.projectId() != null) {
            connection.bindProject(command.projectId(), operator, now);
        }

        DatabaseConnection saved = writeSupport.updateConnection(connection);

        // ── 凭据轮换（成对；同一事务，任一步失败整体回滚）──
        boolean hasUsername = command.username() != null;
        boolean hasPassword = command.password() != null;
        if (hasUsername != hasPassword) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CREDENTIAL_INVALID,
                    "username 与 password 必须成对提供（只给其一 = 拒绝，防「账号换了密码没换」）");
        }
        if (hasUsername) {
            DatabaseCredential credential = credentialRepository
                    .findByConnectionId(tenantId, id)
                    .orElseThrow(() -> new IllegalStateException(
                            "连接 " + id + " 缺少凭据行（1:1 引用被破坏）"));
            credential.replace(
                    new CredentialUsername(command.username()),
                    secretCipher.encrypt(command.password()),
                    secretCipher.currentKeyVersion(),
                    operator,
                    now);
            writeSupport.updateCredential(credential);
        }

        writeSupport.audit(saved.id(), "database.connection.update", true,
                "修改数据库连接「" + saved.name().value() + "」（状态：" + saved.status()
                        + (hasUsername ? "，凭据已轮换" : "") + "）");
        return saved;
    }

    /**
     * 软删连接（连带软删凭据；历史行保留快照 —— 不删）。
     *
     * @param tenantId 租户
     * @param id       连接标识
     * @param version  期望版本（必填）
     * @param confirmed 二次确认
     * @param operator 操作者
     * @param now      当前时刻
     */
    @Transactional
    public void delete(
            long tenantId, long id, Long version, Boolean confirmed, String operator, Instant now) {
        DatabaseConnection connection = queryService.require(tenantId, id);
        if (version == null || version != connection.version()) {
            throw DatabaseWriteSupport.concurrent();
        }
        CommandSupport.requireConfirmed(confirmed, "删除数据库连接（连带删除其凭据，不可恢复）");

        boolean deleted = connectionRepository.softDelete(tenantId, id, connection.version(), now, operator);
        if (!deleted) {
            // 竞态：两次检查之间被他人改过
            throw DatabaseWriteSupport.concurrent();
        }
        // 连带软删凭据（同一事务；冲突则整体回滚——不会出现「连接删了凭据还在」）
        credentialRepository.findByConnectionId(tenantId, id).ifPresent(credential -> {
            credential.softDelete(now);
            writeSupport.updateCredential(credential);
        });

        writeSupport.audit(id, "database.connection.delete", true,
                "删除数据库连接「" + connection.name().value() + "」（凭据连带删除）");
    }

    // ────────────────────────── 内部 ──────────────────────────

    /**
     * 凭据字段校验（新建：必填成对；修改：可选成对）。
     *
     * <p>⚠️ 只判「存在性」（{@code null}）—— **形状**（空串 / 引号 / 长度）由
     * {@code CredentialUsername} / 库层 CHECK 负责，避免同一规则两个实现。
     *
     * @param username  账号名（可空）
     * @param password  明文密码（可空）
     * @param required  新建时 {@code true}（必填）
     */
    private static void requireCredentialPair(String username, String password, boolean required) {
        boolean hasUsername = username != null;
        boolean hasPassword = password != null;
        if (required && !hasUsername && !hasPassword) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CREDENTIAL_REQUIRED, "必须提供凭据（username + password）");
        }
        if (hasUsername != hasPassword) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CREDENTIAL_INVALID,
                    "username 与 password 必须成对提供" + (required ? "" : "（轮换凭据时）"));
        }
    }

    /**
     * 校验 serverId 归属（{@code 04}：不属于本租户 → 404）。
     *
     * <p>⚠️ 降级（{@code 01} D111）：M10 不可用时**跳过校验**（serverId 只是标注——
     * 连接功能不受影响），WARN 留痕。
     *
     * @param tenantId 租户
     * @param serverId 服务器标识（可空 = 不校验）
     */
    private void validateServer(long tenantId, Long serverId) {
        if (serverId == null) {
            return;
        }
        ServerQueryFacade facade = serverQueryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("M10 服务器模块不可用，跳过 serverId 归属校验（租户 {}，serverId {}）", tenantId, serverId);
            return;
        }
        if (facade.findById(tenantId, serverId).isEmpty()) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_SERVER_NOT_FOUND, "服务器不存在：" + serverId);
        }
    }
}
