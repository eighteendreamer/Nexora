package com.nexora.database.application;

import com.nexora.database.domain.DatabaseErrorCode;
import com.nexora.database.domain.model.DatabaseConnection;
import com.nexora.database.domain.model.DatabaseCredential;
import com.nexora.database.domain.repository.DatabaseConnectionRepository;
import com.nexora.database.domain.repository.DatabaseCredentialRepository;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.server.api.ServerQueryFacade;
import com.nexora.server.api.ServerSnapshot;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 连接查询（{@code 04} 端点 1 —— 列表 / 详情）。
 *
 * <h2>⚠️ 凭据字段「永不出现在视图里」（{@code 01} D113）</h2>
 * <p>视图只回显<b>账号名</b>与轮换计数（{@link ConnectionView} 里根本没有密文字段）。
 *
 * <h2>⚠️ {@code serverName} 降级（{@code 01} D111）</h2>
 * <p>M10 不可用时 {@code serverName} 为 {@code null}（前端显示「—」）——
 * <b>连接功能不受影响</b>（serverId 只是标注「这连接来自哪台机器」）。
 * 批量补齐（{@code findByIds}）而不是逐条查。
 */
@Component("databaseConnectionQueryService")
public class ConnectionQueryService {

    /** 每页条数上限（照 M13 的 {@code MAX_PAGE_SIZE}）。 */
    public static final int MAX_PAGE_SIZE = 100;

    private static final Logger log = LoggerFactory.getLogger(ConnectionQueryService.class);

    private final DatabaseConnectionRepository connectionRepository;

    private final DatabaseCredentialRepository credentialRepository;

    private final ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider;

    /**
     * 构造。
     *
     * @param connectionRepository      连接仓储
     * @param credentialRepository      凭据仓储
     * @param serverQueryFacadeProvider M10 服务器查询门面（可选依赖——降级见类注释）
     */
    public ConnectionQueryService(
            DatabaseConnectionRepository connectionRepository,
            DatabaseCredentialRepository credentialRepository,
            ObjectProvider<ServerQueryFacade> serverQueryFacadeProvider) {
        this.connectionRepository = connectionRepository;
        this.credentialRepository = credentialRepository;
        this.serverQueryFacadeProvider = serverQueryFacadeProvider;
    }

    /**
     * 分页列表。
     *
     * @param tenantId 租户
     * @param page     页码（从 1 开始；非法值夹到 1）
     * @param pageSize 每页条数（夹到 [1, {@value #MAX_PAGE_SIZE}]）
     * @return 分页结果
     */
    public ConnectionPage page(long tenantId, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(MAX_PAGE_SIZE, pageSize));
        long total = connectionRepository.count(tenantId);
        List<DatabaseConnection> rows =
                connectionRepository.findPage(tenantId, (safePage - 1) * safeSize, safeSize);
        Map<Long, String> serverNames = resolveServerNames(tenantId, rows);
        List<ConnectionView> views = new ArrayList<>(rows.size());
        for (DatabaseConnection connection : rows) {
            // ⚠️ 必须显式判空再查表：resolveServerNames 在「全都没绑服务器」时返回
            //    **不可变的空 Map**（Map.of()），而不可变集合对 `get(null)` 直接抛 NPE
            //    （不是返回 null）——「列一组没绑服务器的连接」曾因此必 500
            //    （2026-10-13 由 API 集成测试抓到；同族陷阱：Map.of/Set.of 的不可变语义）。
            String serverName =
                    connection.serverId() == null ? null : serverNames.get(connection.serverId());
            views.add(toView(tenantId, connection, serverName));
        }
        return new ConnectionPage(views, safePage, safeSize, total);
    }

    /**
     * 单条详情（**不存在/软删/跨租户一律 404** —— 不泄露存在性）。
     *
     * @param tenantId 租户
     * @param id       连接标识
     * @return 视图
     * @throws NexoraException 不存在（404）
     */
    public ConnectionView detail(long tenantId, long id) {
        DatabaseConnection connection = require(tenantId, id);
        return toView(tenantId, connection, resolveServerName(tenantId, connection.serverId()));
    }

    /**
     * 取一条**存在且未软删**的连接（跨租户 = 404）。
     *
     * @param tenantId 租户
     * @param id       连接标识
     * @return 连接
     * @throws NexoraException 不存在（404）
     */
    public DatabaseConnection require(long tenantId, long id) {
        return connectionRepository
                .findById(tenantId, id)
                .orElseThrow(() -> new NexoraException(
                        DatabaseErrorCode.DATABASE_CONNECTION_NOT_FOUND, "数据库连接不存在：" + id));
    }

    /**
     * 装配视图。
     *
     * @param tenantId   租户
     * @param connection 连接
     * @return 视图（含凭据账号名与服务器名）
     */
    public ConnectionView viewOf(long tenantId, DatabaseConnection connection) {
        return toView(tenantId, connection, resolveServerName(tenantId, connection.serverId()));
    }

    private ConnectionView toView(
            long tenantId, DatabaseConnection connection, String serverName) {
        // ⚠️ 凭据按 connection_id 点查（uk 唯一索引即点查 —— 03 §2.2 的「热路径」注释）。
        //    行在创建时与连接同事务写入，正常必然存在；缺失说明数据被外部改坏了 ——
        //    以 500 暴露（fail-fast），而不是给一个假的 username。
        DatabaseCredential credential = credentialRepository
                .findByConnectionId(tenantId, connection.id())
                .orElseThrow(() -> new IllegalStateException(
                        "连接 " + connection.id() + " 缺少凭据行（1:1 引用被破坏）"));
        return new ConnectionView(
                connection.id(),
                connection.name().value(),
                connection.kind(),
                connection.host().value(),
                connection.port().value(),
                connection.databaseName() == null ? null : connection.databaseName().value(),
                connection.params(),
                connection.serverId(),
                serverName,
                connection.projectId(),
                credential.username().value(),
                credential.rotationNo(),
                connection.status(),
                connection.version(),
                connection.createdAt(),
                connection.updatedAt());
    }

    /**
     * 批量解析服务器名（降级：M10 不可用 / 查不到 → {@code null}）。
     *
     * @param tenantId 租户
     * @param rows     连接行
     * @return serverId → name（缺失的键即降级）
     */
    private Map<Long, String> resolveServerNames(long tenantId, List<DatabaseConnection> rows) {
        Set<Long> ids = new HashSet<>();
        for (DatabaseConnection connection : rows) {
            if (connection.serverId() != null) {
                ids.add(connection.serverId());
            }
        }
        if (ids.isEmpty()) {
            return Map.of();
        }
        ServerQueryFacade facade = serverQueryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("M10 服务器模块不可用，{} 条连接的 serverName 降级为 null（租户 {}）", rows.size(), tenantId);
            return Map.of();
        }
        Map<Long, String> names = new HashMap<>();
        for (ServerSnapshot snapshot : facade.findByIds(tenantId, ids)) {
            names.put(snapshot.id(), snapshot.name());
        }
        return names;
    }

    /**
     * 单条解析服务器名（降级：{@code null}）。
     *
     * @param tenantId 租户
     * @param serverId 服务器标识（可空）
     * @return 服务器名；不可解析时 {@code null}
     */
    private String resolveServerName(long tenantId, Long serverId) {
        if (serverId == null) {
            return null;
        }
        ServerQueryFacade facade = serverQueryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("M10 服务器模块不可用，serverName 降级为 null（租户 {}，serverId {}）", tenantId, serverId);
            return null;
        }
        return facade.findById(tenantId, serverId).map(ServerSnapshot::name).orElse(null);
    }

    /**
     * 连接分页切片。
     *
     * @param records  当前页
     * @param page     页码
     * @param pageSize 每页条数
     * @param total    总数
     */
    public record ConnectionPage(List<ConnectionView> records, int page, int pageSize, long total) {
    }
}
