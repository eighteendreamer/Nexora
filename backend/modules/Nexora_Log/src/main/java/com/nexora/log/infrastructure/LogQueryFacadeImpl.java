package com.nexora.log.infrastructure;

import com.nexora.log.api.LogLineSnapshot;
import com.nexora.log.api.LogQueryFacade;
import com.nexora.log.application.LogSearchService;
import com.nexora.log.domain.port.LogSearchPort;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * {@link LogQueryFacade} 的唯一实现（在<strong>基础设施层</strong> —— 与 M10 的
 * {@code ServerExecutionFacadeImpl} 同一位置）。
 *
 * <p>⚠️ 它只是<strong>薄委托</strong>：把门面参数翻译成 {@code LogSearchService} 的检索，
 * 再把结果裁成 {@link LogLineSnapshot}。不做任何判定
 * （租户、夹紧、降级都在服务层与领域 —— 它「顺手再做一次」就会出现两份规则）。
 */
@Component("logQueryFacade")
public class LogQueryFacadeImpl implements LogQueryFacade {

    private final LogSearchService searchService;

    /**
     * 构造。
     *
     * @param searchService 检索服务
     */
    public LogQueryFacadeImpl(LogSearchService searchService) {
        this.searchService = searchService;
    }

    @Override
    public List<LogLineSnapshot> search(
            long tenantId, long serverId, Instant from, Instant to, String keyword, int limit) {
        if (from == null || to == null) {
            // 门面契约要求必填 —— 缺失是调用方的 bug，立刻失败（300 行内很难查）。
            throw new com.nexora.core.common.exception.NexoraException(
                    com.nexora.core.common.exception.ErrorCode.BAD_REQUEST,
                    "时间窗必填（from / to）");
        }
        LogSearchService.SearchPageView page = searchService.search(
                tenantId, serverId, null, keyword, false, false,
                from.toString(), to.toString(), limit, "BACKWARD");
        return page.lines().stream()
                .map(line -> new LogLineSnapshot(line.timestamp(), line.line(), line.sourceId()))
                .toList();
    }
}
