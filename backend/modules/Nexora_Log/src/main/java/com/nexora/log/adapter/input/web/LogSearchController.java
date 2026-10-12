package com.nexora.log.adapter.input.web;

import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.log.adapter.input.web.dto.LimitsResponse;
import com.nexora.log.adapter.input.web.dto.SearchResponse;
import com.nexora.log.application.LogSearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 检索与上限端点（{@code 04} §2.1 的端点 1 + §2.5 的端点 9）。
 *
 * <h2>⚠️⚠️ Loki 不可达 → 200 + {@code degradations}（不是 5xx）</h2>
 * <p>「日志存储挂了」是<strong>世界的状态</strong> —— 报错会让页面把
 * 「存储挂了」与「查询写错了」混起来（M12 容器页的同一判据）。
 *
 * <h2>⚠️ 跟随（实时）用<u>同一个端点</u>：{@code direction=FORWARD} + 前端轮询</h2>
 * <p>平台<strong>不引入 SSE</strong>（无先例）；跟随就是「拿上一批最后一行的时间戳
 * 再问一次」（{@code 04} §一）。
 */
@Tag(name = "日志检索", description = "日志检索与上限元数据")
@RestController
@RequestMapping("/api/v1/log")
public class LogSearchController {

    private final LogSearchService searchService;

    /**
     * 构造。
     *
     * @param searchService 检索服务
     */
    public LogSearchController(LogSearchService searchService) {
        this.searchService = searchService;
    }

    /**
     * 日志检索（端点 1）。
     *
     * <p>⚠️ {@code from}/{@code to} <strong>是游标格式的字符串</strong>
     * （ISO-8601，可能带 {@code |k} 后缀）—— 由服务层解码，
     * 非法值 → 400 {@code LOG_QUERY_INVALID}。
     *
     * @param serverId      服务器过滤
     * @param sourceId      源过滤
     * @param keyword       关键字
     * @param regex         是否正则
     * @param caseSensitive 是否大小写敏感
     * @param from          起点（必填）
     * @param to            终点（必填）
     * @param limit         条数（可空 = 100）
     * @param direction     方向（可空 = BACKWARD；FORWARD = 跟随）
     * @return 检索结果（含降级标记）
     */
    @GetMapping("/search")
    @RequiresPermission("log:view")
    @Operation(summary = "日志检索（Loki 不可达时 200 + degradations）")
    @SuppressWarnings("ParameterNumber")
    public Result<SearchResponse> search(
            @RequestParam(required = false) Long serverId,
            @RequestParam(required = false) Long sourceId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "false") boolean regex,
            @RequestParam(defaultValue = "false") boolean caseSensitive,
            @RequestParam String from,
            @RequestParam String to,
            @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) String direction) {
        LogSearchService.SearchPageView page = searchService.search(
                TenantContext.requireId(), serverId, sourceId, keyword, regex, caseSensitive,
                from, to, limit, direction);
        SearchResponse response = SearchResponse.from(page);
        if (page.degraded()) {
            return Result.success(response, List.of(Degradation.of(
                    "loki", "LOG_STORAGE_UNAVAILABLE",
                    "日志存储当前不可用（Loki 不可达）——结果为空不代表没有日志，请稍后重试")));
        }
        return Result.success(response);
    }

    /**
     * 上限元数据（端点 9 —— 前端**不硬编码**保留期 / 跨度 / 条数上限）。
     *
     * @return 上限
     */
    @GetMapping("/limits")
    @RequiresPermission("log:view")
    @Operation(summary = "有效上限（保留期 / 查询跨度 / 条数 —— 供时间选择器预校验）")
    public Result<LimitsResponse> limits() {
        return Result.success(LimitsResponse.from(
                searchService.limits(TenantContext.requireId())));
    }
}
