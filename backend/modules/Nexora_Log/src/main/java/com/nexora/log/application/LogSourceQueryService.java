package com.nexora.log.application;

import com.nexora.log.domain.model.LogSource;
import com.nexora.log.domain.model.SourceCursor;
import com.nexora.log.domain.port.ServerNamePort;
import com.nexora.log.domain.repository.LogCursorRepository;
import com.nexora.log.domain.repository.LogSourceRepository;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 日志源读操作（{@code 04} §2.2 的端点 2：列表）。
 *
 * <p>每行带<strong>游标摘要</strong>（否则「源还在、但采不动了」看不见）与
 * <strong>服务器名</strong>（服务端批量补齐 —— 前端不跨模块调 M10）。
 */
@Component("logSourceQueryService")
public class LogSourceQueryService {

    /** 每页上限（防「pageSize=10 万」把内存打爆）。 */
    public static final int MAX_PAGE_SIZE = 100;

    private final LogSourceRepository sourceRepository;
    private final LogCursorRepository cursorRepository;
    private final ServerNamePort serverNamePort;

    /**
     * 构造。
     *
     * @param sourceRepository 源仓储
     * @param cursorRepository 游标仓储
     * @param serverNamePort   服务器名端口
     */
    public LogSourceQueryService(
            LogSourceRepository sourceRepository,
            LogCursorRepository cursorRepository,
            ServerNamePort serverNamePort) {
        this.sourceRepository = sourceRepository;
        this.cursorRepository = cursorRepository;
        this.serverNamePort = serverNamePort;
    }

    /**
     * 一行（源 + 游标摘要 + 服务器名）。
     *
     * @param source     源
     * @param cursor     游标（**可空** = 缺行；正常不会有 —— 创建源时会建初始行）
     * @param serverName 服务器名（**可空** = 服务器已被删）
     */
    public record SourceView(LogSource source, SourceCursor cursor, String serverName) {
    }

    /**
     * 一页。
     *
     * @param records  记录
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @param total    总数
     */
    public record SourcePage(List<SourceView> records, int page, int pageSize, long total) {
    }

    /**
     * 分页查询。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器过滤（可空）
     * @param page     页码（从 1 开始；非法值夹到 1）
     * @param pageSize 每页条数（夹到 [1, 100]）
     * @return 页
     */
    public SourcePage page(long tenantId, Long serverId, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(MAX_PAGE_SIZE, pageSize));
        List<LogSource> sources = sourceRepository.findPage(
                tenantId, serverId, (safePage - 1) * safeSize, safeSize);
        long total = sourceRepository.count(tenantId, serverId);

        List<Long> ids = sources.stream().map(LogSource::id).toList();
        Map<Long, SourceCursor> cursors = cursorRepository.findBySourceIds(ids);
        Set<Long> serverIds = new LinkedHashSet<>();
        sources.forEach(source -> serverIds.add(source.serverId()));
        Map<Long, String> serverNames = serverNamePort.findNames(tenantId, serverIds);

        List<SourceView> records = sources.stream()
                .map(source -> new SourceView(
                        source, cursors.get(source.id()), serverNames.get(source.serverId())))
                .toList();
        return new SourcePage(records, safePage, safeSize, total);
    }
}
