package com.nexora.server.application;

import com.nexora.server.application.query.ServerGroupView;
import com.nexora.server.domain.model.ServerGroup;
import com.nexora.server.domain.repository.ServerGroupRepository;
import com.nexora.server.domain.repository.ServerRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 服务器分组查询服务。
 *
 * <h2>⚠️ {@code serverCount} 是逐组查的</h2>
 * <p>分组是<strong>小的配置集</strong>（一个租户通常几个到几十个），
 * 而「组内服务器数」需要按组聚合。
 * <p>若分组数增长到几百个，这里会变成 N 次查询 ——
 * 那时应当改成<strong>一次 GROUP BY</strong>。
 * <p>⚠️ <strong>当前不做那次优化</strong>：在几十个分组下，
 * 一次 GROUP BY 与 N 次查询的差别不可测，而 GROUP BY 会让代码复杂一档。
 */
@Service("serverGroupQueryService")
public class ServerGroupQueryService {

    private final ServerAccessGuard guard;
    private final ServerGroupRepository groupRepository;
    private final ServerRepository serverRepository;

    /**
     * 构造。
     *
     * @param guard            访问守卫
     * @param groupRepository  分组仓储
     * @param serverRepository 服务器仓储（数组成员数用）
     */
    public ServerGroupQueryService(
            ServerAccessGuard guard,
            ServerGroupRepository groupRepository,
            ServerRepository serverRepository) {
        this.guard = guard;
        this.groupRepository = groupRepository;
        this.serverRepository = serverRepository;
    }

    /**
     * 查全部分组。
     *
     * @return 分组列表（按 {@code sortOrder} 排序）
     */
    @Transactional(readOnly = true)
    public List<ServerGroupView> list() {
        long tenantId = guard.tenantId();
        return groupRepository.findAll(tenantId).stream()
                .map(group -> toView(tenantId, group))
                .toList();
    }

    /**
     * 装配一个分组视图。
     *
     * @param tenantId 租户标识
     * @param group    分组
     * @return 视图
     */
    private ServerGroupView toView(long tenantId, ServerGroup group) {
        Long id = group.id();
        long serverCount = id == null
                ? 0L
                : serverRepository.findNamesByGroupId(tenantId, id).size();
        return new ServerGroupView(
                id == null ? 0L : id,
                group.name().value(),
                group.description(),
                group.sortOrder(),
                serverCount,
                group.version(),
                group.updatedAt());
    }
}
