package com.nexora.log.adapter.output.server;

import com.nexora.log.domain.port.ServerNamePort;
import com.nexora.server.api.ServerQueryFacade;
import com.nexora.server.api.ServerSnapshot;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 服务器名适配器：把 {@link ServerNamePort} 接到 M10 的 {@code api} 上。
 *
 * <p>⚠️ 只依赖 M10 的 {@code api} 包；批量查（{@code findByIds}）——
 * <strong>一次查询</strong>，不是 N+1（{@code 07} §九 第 2 条回写）。
 */
@Component("logServerNameAdapter")
public class ServerNameAdapter implements ServerNamePort {

    private final ServerQueryFacade serverQueryFacade;

    /**
     * 构造。
     *
     * @param serverQueryFacade M10 的服务器查询门面
     */
    public ServerNameAdapter(ServerQueryFacade serverQueryFacade) {
        this.serverQueryFacade = serverQueryFacade;
    }

    @Override
    public Map<Long, String> findNames(long tenantId, Collection<Long> serverIds) {
        if (serverIds == null || serverIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> names = new LinkedHashMap<>();
        for (ServerSnapshot server : serverQueryFacade.findByIds(tenantId, serverIds)) {
            names.put(server.id(), server.name());
        }
        return names;
    }
}
