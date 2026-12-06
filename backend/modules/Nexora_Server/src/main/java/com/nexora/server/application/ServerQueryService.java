package com.nexora.server.application;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.server.application.query.ServerDetailView;
import com.nexora.server.application.query.ServerListView;
import com.nexora.server.application.query.ServerQuery;
import com.nexora.server.domain.model.Server;
import com.nexora.server.domain.model.ServerCredential;
import com.nexora.server.domain.model.ServerGroup;
import com.nexora.server.domain.repository.ServerCredentialRepository;
import com.nexora.server.domain.repository.ServerGroupRepository;
import com.nexora.server.domain.repository.ServerRepository;
import com.nexora.server.domain.repository.ServerTagLinkRepository;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 服务器查询服务（列表 / 详情）。
 *
 * <h2>⚠️ 列表的「批量装配」是<u>刻意的</u>，不是过早优化</h2>
 * <p>列表项要显示「分组名」「凭据名」「标签」，而它们在三张不同的表里。
 * 逐行查会得到 <strong>1 + 3N 次查询</strong>（20 行 → 61 次）。
 * <p>本类改为：
 * <ol>
 *   <li>一次查服务器（分页）；</li>
 *   <li>一次查<strong>全部</strong>分组与凭据（它们是小的配置集，一个租户通常几十条）；</li>
 *   <li>一次<strong>批量</strong>查这些服务器的标签关联。</li>
 * </ol>
 * <p>共 <strong>4 次</strong>查询，与页大小无关。
 *
 * <h2>⚠️ 本类<u>不返回</u>凭据内容</h2>
 * <p>只返回凭据的<strong>名称</strong>（界面上显示「用的是哪个凭据」）。
 * 密文与明文都<strong>不出现在任何读模型里</strong>。
 */
@Service("serverQueryService")
public class ServerQueryService {

    private final ServerAccessGuard guard;
    private final ServerRepository serverRepository;
    private final ServerGroupRepository groupRepository;
    private final ServerCredentialRepository credentialRepository;
    private final ServerTagLinkRepository tagLinkRepository;

    /**
     * 构造。
     *
     * @param guard                访问守卫
     * @param serverRepository     服务器仓储
     * @param groupRepository      分组仓储
     * @param credentialRepository 凭据仓储
     * @param tagLinkRepository    标签关联仓储
     */
    public ServerQueryService(
            ServerAccessGuard guard,
            ServerRepository serverRepository,
            ServerGroupRepository groupRepository,
            ServerCredentialRepository credentialRepository,
            ServerTagLinkRepository tagLinkRepository) {
        this.guard = guard;
        this.serverRepository = serverRepository;
        this.groupRepository = groupRepository;
        this.credentialRepository = credentialRepository;
        this.tagLinkRepository = tagLinkRepository;
    }

    /**
     * 列表查询。
     *
     * <p>⚠️ <strong>租户来自 {@link ServerAccessGuard}</strong>，
     * 由它从 {@code TenantContext} 取 —— <strong>绝不从请求参数取</strong>。
     *
     * @param query 查询条件（**不含租户**，租户由本方法补）
     * @return 分页结果
     */
    @Transactional(readOnly = true)
    public PageSlice<ServerListView> list(ServerQuery query) {
        long tenantId = guard.tenantId();
        // ⚠️ 用服务端的租户覆盖调用方传入的 —— 这是「租户不来自请求参数」的落点
        ServerQuery scoped = new ServerQuery(
                tenantId, query.pageNumber(), query.pageSize(), query.keyword(),
                query.groupId(), query.environment(), query.onlineStatus(), query.tagIds());

        PageSlice<Server> slice = serverRepository.list(scoped);
        if (slice.items().isEmpty()) {
            return new PageSlice<>(List.of(), slice.total(), slice.pageNumber(), slice.pageSize());
        }

        Map<Long, String> groupNames = groupRepository.findAll(tenantId).stream()
                .collect(Collectors.toMap(ServerGroup::id, g -> g.name().value(), (a, b) -> a));
        Map<Long, String> credentialNames = credentialRepository.findAll(tenantId).stream()
                .collect(Collectors.toMap(ServerCredential::id, c -> c.name().value(), (a, b) -> a));
        Map<Long, List<Long>> tags = tagLinkRepository.findTagIdsByServerIds(
                tenantId, slice.items().stream().map(Server::id).toList());

        List<ServerListView> items = slice.items().stream()
                .map(server -> toListView(server, groupNames, credentialNames, tags))
                .toList();
        return new PageSlice<>(items, slice.total(), slice.pageNumber(), slice.pageSize());
    }

    /**
     * 详情查询。
     *
     * @param serverId 服务器标识
     * @return 详情读模型（端口 / 指标由观测查询服务在 Web 层补上）
     * @throws com.nexora.core.common.exception.NexoraException 不存在
     */
    @Transactional(readOnly = true)
    public ServerDetailView detail(long serverId) {
        long tenantId = guard.tenantId();
        Server server = guard.requireServer(serverId);

        Map<Long, String> groupNames = server.groupId() == null
                ? Map.of()
                : groupRepository.findById(tenantId, server.groupId())
                        .map(g -> Map.of(g.id(), g.name().value()))
                        .orElse(Map.of());
        Map<Long, String> credentialNames = server.credentialId() == null
                ? Map.of()
                : credentialRepository.findById(tenantId, server.credentialId())
                        .map(c -> Map.of(c.id(), c.name().value()))
                        .orElse(Map.of());
        Map<Long, List<Long>> tags = tagLinkRepository.findTagIdsByServerIds(
                tenantId, List.of(serverId));

        return new ServerDetailView(
                toListView(server, groupNames, credentialNames, tags),
                server.description(),
                server.osInfo(),
                server.hostKey());
    }

    /**
     * 装配一个列表项。
     *
     * @param server          服务器
     * @param groupNames      分组名映射
     * @param credentialNames 凭据名映射
     * @param tags            标签映射
     * @return 列表读模型
     */
    private static ServerListView toListView(
            Server server,
            Map<Long, String> groupNames,
            Map<Long, String> credentialNames,
            Map<Long, List<Long>> tags) {
        Long id = server.id();
        Long groupId = server.groupId();
        Long credentialId = server.credentialId();
        return new ServerListView(
                id == null ? 0L : id,
                server.name().value(),
                server.host().value(),
                server.port().value(),
                server.sshUser().value(),
                server.environment().name(),
                server.onlineStatus().name(),
                server.lastSeenAt(),
                groupId,
                lookup(groupNames, groupId),
                credentialId,
                lookup(credentialNames, credentialId),
                tags.getOrDefault(id, List.of()),
                server.hostKey() == null ? null : server.hostKey().display(),
                server.version(),
                server.updatedAt(),
                server.privateIp(),
                server.cloudProvider(),
                server.region(),
                server.ownerName());
    }

    /**
     * 从映射里取名字（键为 {@code null} 时返回 {@code null}）。
     *
     * @param names 映射
     * @param key   键
     * @return 名字，可为 {@code null}
     */
    private static String lookup(Map<Long, String> names, Long key) {
        return key == null ? null : names.get(key);
    }

}
