package com.nexora.log.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.log.domain.LogErrorCode;
import com.nexora.log.domain.model.LogPage;
import com.nexora.log.domain.model.LogQuery;
import com.nexora.log.domain.model.QueryWindow;
import com.nexora.log.domain.model.SearchDirection;
import com.nexora.log.domain.port.LogSearchPort;
import com.nexora.log.domain.repository.LogSourceRepository;
import com.nexora.log.domain.service.SearchCursorCodec;
import com.nexora.log.infrastructure.LogSettings;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import org.springframework.stereotype.Component;

/**
 * 日志检索（{@code 04} 端点 1）与上限查询（端点 9）。
 *
 * <h2>⚠️ 「夹紧 / 拒绝」的分界（{@code 09} §3.4 的判据）</h2>
 * <ul>
 *   <li>{@code from}/{@code to} 的 {@code |k} 后缀由 {@link SearchCursorCodec} 解码
 *       （翻页游标）；非法时间/方向/正则 → <strong>400 {@code LOG_QUERY_INVALID}</strong>；</li>
 *   <li>区间夹紧（保留期 / now）与跨度拒绝在 {@link QueryWindow#of}；</li>
 *   <li>{@code limit} 由 {@link LogQuery} 的紧凑构造器<strong>夹紧</strong>。</li>
 * </ul>
 */
@Component("logSearchService")
public class LogSearchService {

    private final LogSearchPort searchPort;
    private final LogSourceRepository sourceRepository;
    private final LogSettings settings;

    /**
     * 构造。
     *
     * @param searchPort       检索端口（Loki）
     * @param sourceRepository 源仓储（补 {@code sourceName}）
     * @param settings         配置（保留期 / 跨度上限）
     */
    public LogSearchService(
            LogSearchPort searchPort, LogSourceRepository sourceRepository, LogSettings settings) {
        this.searchPort = searchPort;
        this.sourceRepository = sourceRepository;
        this.settings = settings;
    }

    /**
     * 一行（含源名）。
     *
     * @param timestamp  时间戳
     * @param line       正文（原样）
     * @param sourceId   源 id
     * @param sourceName 源名（可空 = 源配置已被删？—— v1 不会；防御性可空）
     */
    public record SearchLineView(Instant timestamp, String line, long sourceId, String sourceName) {
    }

    /**
     * 一页。
     *
     * @param lines    行
     * @param hasMore  是否有更多
     * @param nextFrom 游标（= 本批最后一行的 ts + {@code |k}；空页为 {@code null}）
     * @param degraded 存储是否不可达（不可达时空页 + 页面降级提示）
     */
    public record SearchPageView(
            List<SearchLineView> lines, boolean hasMore, String nextFrom, boolean degraded) {
    }

    /**
     * 检索。
     *
     * @param tenantId      租户标识
     * @param serverId      服务器过滤（可空）
     * @param sourceId      源过滤（可空）
     * @param keyword       关键字（可空）
     * @param regex         是否正则
     * @param caseSensitive 是否大小写敏感（默认 false）
     * @param fromRaw       起点（ISO 或 {@code ISO|k} 游标）
     * @param toRaw         终点（同上）
     * @param limit         条数（可空 = 100）
     * @param directionRaw  方向（可空 = BACKWARD；非法 → 400）
     * @return 页
     */
    @SuppressWarnings("ParameterNumber")
    public SearchPageView search(
            long tenantId, Long serverId, Long sourceId, String keyword, boolean regex,
            boolean caseSensitive, String fromRaw, String toRaw, Integer limit,
            String directionRaw) {
        SearchCursorCodec.Boundary from = SearchCursorCodec.decode(fromRaw);
        SearchCursorCodec.Boundary to = SearchCursorCodec.decode(toRaw);
        SearchDirection direction = parseDirection(directionRaw);
        if (regex && keyword != null && !keyword.isBlank()) {
            try {
                Pattern.compile(keyword);
            } catch (PatternSyntaxException ex) {
                throw new NexoraException(
                        LogErrorCode.LOG_QUERY_INVALID, "正则编译失败：" + ex.getDescription());
            }
        }
        QueryWindow window = QueryWindow.of(
                from.timestamp(), to.timestamp(),
                settings.retentionDays(tenantId), settings.maxSpanHours(tenantId), Instant.now());
        if (window.isEmpty()) {
            // ⚠️ 整个区间早于保留期（夹紧后倒置）→ **空页、不查 Loki**
            //    （倒着的 start/end 会被 Loki 拒绝；「没有数据」是正常结果）。
            return new SearchPageView(List.of(), false, null, false);
        }
        int boundarySkip = direction == SearchDirection.BACKWARD ? to.skip() : from.skip();
        LogQuery query = new LogQuery(
                serverId, sourceId, keyword, regex, caseSensitive, window,
                limit == null ? LogQuery.DEFAULT_LIMIT : limit, direction, boundarySkip);

        LogSearchPort.SearchOutcome outcome = searchPort.search(tenantId, query);
        return toView(tenantId, outcome);
    }

    /**
     * 上限（{@code 04} 端点 9 —— 前端**不硬编码**）。
     *
     * @param tenantId 租户标识
     * @return 上限
     */
    public Limits limits(long tenantId) {
        return new Limits(
                settings.retentionDays(tenantId),
                settings.maxSpanHours(tenantId),
                LogQuery.MAX_LIMIT);
    }

    /**
     * 上限的对外形状。
     *
     * @param retentionDays 保留天数（页面文案 + 夹紧）
     * @param maxSpanHours  单次查询跨度上限（小时）
     * @param maxLimit      条数上限
     */
    public record Limits(int retentionDays, int maxSpanHours, int maxLimit) {
    }

    /**
     * 结果 → 视图（补 sourceName）。
     *
     * @param tenantId 租户标识
     * @param outcome  端口结果
     * @return 视图
     */
    private SearchPageView toView(long tenantId, LogSearchPort.SearchOutcome outcome) {
        LogPage page = outcome.page();
        Set<Long> sourceIds = new LinkedHashSet<>();
        page.lines().forEach(line -> sourceIds.add(line.sourceId()));
        Map<Long, com.nexora.log.domain.model.LogSource> sources =
                sourceRepository.findByIds(tenantId, sourceIds);
        List<SearchLineView> lines = page.lines().stream()
                .map(line -> new SearchLineView(
                        line.timestamp(), line.line(), line.sourceId(),
                        sources.get(line.sourceId()) == null
                                ? null : sources.get(line.sourceId()).name()))
                .toList();
        return new SearchPageView(lines, page.hasMore(), page.nextFrom(), outcome.degraded());
    }

    /**
     * 解析方向（可空 → BACKWARD；非法 → 400）。
     *
     * @param raw 原文
     * @return 方向
     */
    private static SearchDirection parseDirection(String raw) {
        if (raw == null || raw.isBlank()) {
            return SearchDirection.BACKWARD;
        }
        try {
            return SearchDirection.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new NexoraException(
                    LogErrorCode.LOG_QUERY_INVALID, "direction 只能是 BACKWARD 或 FORWARD：" + raw);
        }
    }
}
