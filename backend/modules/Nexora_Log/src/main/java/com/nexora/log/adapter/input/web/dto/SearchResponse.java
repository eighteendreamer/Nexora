package com.nexora.log.adapter.input.web.dto;

import com.nexora.log.application.LogSearchService;
import java.time.Instant;
import java.util.List;

/**
 * 检索响应（{@code 04} §3.1 的 {@code data} 部分）。
 *
 * <p>⚠️ 降级（Loki 不可达）走平台信封的 {@code degradations}
 * （{@code Result.success(data, degradations)}）—— 本 DTO 的 {@code lines} 为空时，
 * 调用方<strong>必须看 {@code degradations}</strong> 才能分清「没有匹配」与「存储挂了」。
 *
 * @param lines    行（按方向排序；**服务端序**，前端不重排）
 * @param hasMore  是否有更多
 * @param nextFrom 游标（= 本批最后一行的 ts + {@code |k}；空页为 {@code null}）
 */
public record SearchResponse(List<SearchLineResponse> lines, boolean hasMore, String nextFrom) {

    /**
     * 一行。
     *
     * @param timestamp  时间戳（毫秒显示由前端决定；原值是纳秒精度）
     * @param line       正文（原样）
     * @param sourceId   源 id
     * @param sourceName 源名（可空）
     */
    public record SearchLineResponse(
            Instant timestamp, String line, long sourceId, String sourceName) {

        /**
         * 由视图转换。
         *
         * @param view 服务层行
         * @return 响应行
         */
        static SearchLineResponse from(LogSearchService.SearchLineView view) {
            return new SearchLineResponse(
                    view.timestamp(), view.line(), view.sourceId(), view.sourceName());
        }
    }

    /**
     * 由服务页转换。
     *
     * @param page 服务层页
     * @return 响应
     */
    public static SearchResponse from(LogSearchService.SearchPageView page) {
        return new SearchResponse(
                page.lines().stream().map(SearchLineResponse::from).toList(),
                page.hasMore(), page.nextFrom());
    }
}
