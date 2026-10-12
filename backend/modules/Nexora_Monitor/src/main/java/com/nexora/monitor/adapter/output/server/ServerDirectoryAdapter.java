package com.nexora.monitor.adapter.output.server;

import com.nexora.monitor.domain.port.ServerDirectoryPort;
import com.nexora.server.api.ServerQueryFacade;
import com.nexora.server.api.ServerSnapshot;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 服务器目录适配器：把 {@link ServerDirectoryPort} 接到 M10 的 {@code api} 上。
 *
 * <h2>⚠️ 只依赖 M10 的 {@code api} 包</h2>
 * <p>{@code AGENTS.md}：跨模块只能经 {@code Public API / Facade}、领域事件、基础设施适配器。
 *
 * <h2>⚠️ 在线状态用 M10 的 {@code isOnline}，不自己比较字符串</h2>
 * <p>M10 的 {@code isOnline} javadoc 逐字写着：单独提供这个方法是为了让
 * 「什么算在线」<strong>只有一处实现</strong>。
 * 本适配器<strong>照用</strong> —— 即使 {@code ServerSnapshot} 里已经有
 * {@code onlineStatus} 字符串（自己比较它等于<strong>复制那份规则</strong>，
 * 而两份规则迟早不一致）。
 *
 * <h2>⚠️ 已知代价：本方法有 N+1（如实登记，不装作没有）</h2>
 * <p>{@code page(...)} 里<strong>逐台</strong>调 {@code isOnline} ——
 * 而 {@code page} 已经把那些服务器查出来了，因此每一台都多一次按主键查询。
 * <p>⚠️ <strong>为什么不直接用 {@code ServerSnapshot.onlineStatus} 字符串</strong>：
 * 那需要本适配器知道「{@code ONLINE} 这个字面量算在线、且它必须是『探测型』状态」——
 * 那正是 M10 的 {@code isOnline} 里<strong>已经写过一次</strong>的规则。
 * <strong>「快」与「只有一份规则」在这里冲突，本稿选了后者。</strong>
 * <p>⚠️ <strong>根治方案（需动 M10）</strong>：给 {@code ServerSnapshot} 加一个
 * {@code online} 分量 —— 但那会改变一个<strong>已交付 record 的分量</strong>，
 * 所有消费方必须强制重编（{@code MEMORY.md} 2.1 的 {@code NoSuchMethodError} 陷阱）。
 * → <strong>已登记，未执行</strong>。第一阶段每页 ≤ 100 台，可接受。
 */
@Component("monitorServerDirectoryAdapter")
public class ServerDirectoryAdapter implements ServerDirectoryPort {

    private final ServerQueryFacade serverQueryFacade;

    /**
     * 构造。
     *
     * @param serverQueryFacade M10 的服务器查询门面
     */
    public ServerDirectoryAdapter(ServerQueryFacade serverQueryFacade) {
        this.serverQueryFacade = serverQueryFacade;
    }

    @Override
    public List<ServerCard> page(long tenantId, int pageNumber, int pageSize) {
        List<ServerSnapshot> servers = serverQueryFacade.findPage(tenantId, pageNumber, pageSize);
        return servers.stream()
                .map(server -> new ServerCard(
                        server.id(),
                        server.name(),
                        serverQueryFacade.isOnline(tenantId, server.id())))
                .toList();
    }

    @Override
    public java.util.Optional<ServerAddress> find(long tenantId, long serverId) {
        // ⚠️ 用 M10 的 `findById`（带租户）—— 跨租户与「不存在」都得到空，
        //    由应用层统一转成 404。
        return serverQueryFacade
                .findById(tenantId, serverId)
                .map(server -> new ServerAddress(server.id(), server.name(), server.host()));
    }
}
