package com.nexora.monitor.adapter.input.web;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.monitor.adapter.input.web.dto.LatestSampleResponse;
import com.nexora.monitor.adapter.input.web.dto.MetricKindResponse;
import com.nexora.monitor.adapter.input.web.dto.MetricSeriesResponse;
import com.nexora.monitor.adapter.input.web.dto.OverviewResponse;
import com.nexora.monitor.application.MetricQueryService;
import com.nexora.monitor.domain.MonitorErrorCode;
import com.nexora.monitor.domain.model.Granularity;
import com.nexora.monitor.domain.model.MetricKind;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 指标读端点（{@code 04-api-contract} §2.1 的端点 1–4）。
 *
 * <h2>⚠️ 四个端点<u>全部</u>要 {@code monitor:view}</h2>
 * <p>与 M20 的收件箱<strong>刻意不同</strong>：M20 的收件箱是「<strong>我自己的</strong>通知」
 * （登录用户天然可用，因此没有权限点）；而监控数据是
 * 「<strong>租户的</strong>服务器状态」—— 租户<strong>有理由</strong>决定谁能看
 * （{@code 04} §1.1）。
 *
 * <h2>⚠️ 租户<u>不</u>从请求里取</h2>
 * <p>一律走 {@link TenantContext#requireId()}（服务端上下文）——
 * 接受客户端传 {@code tenantId} 等于把租户隔离交给调用方（{@code 04} §一）。
 *
 * <h2>⚠️⚠️ 「窗口内没有数据」<u>不</u>是错误</h2>
 * <p>返回 {@code points: []} 或 {@code avg: null}，<strong>不是 404</strong> ——
 * 报 404 会让前端把它当成异常（{@code 04} §4.1）。
 * 而<strong>参数本身不合法</strong>（{@code kind} 未知 / {@code dimension} 不适用 /
 * 两个互斥参数同时给 / 区间非法）才是 <strong>400</strong>。
 */
@Tag(name = "监控指标", description = "总览、指标序列、最新样本、指标清单")
@RestController
@RequestMapping("/api/v1/monitor")
public class MonitorMetricController {

    /** 不传时间范围时的默认窗口（{@code §42} 的「过去 24h」）。 */
    private static final Duration DEFAULT_WINDOW = Duration.ofHours(24);

    private final MetricQueryService metricQueryService;

    /**
     * 构造。
     *
     * @param metricQueryService 指标查询服务
     */
    public MonitorMetricController(MetricQueryService metricQueryService) {
        this.metricQueryService = metricQueryService;
    }

    /**
     * 总览（端点 1）。
     *
     * @return 服务器卡片 + 告警计数
     */
    @GetMapping("/overview")
    @RequiresPermission("monitor:view")
    @Operation(summary = "总览：各服务器当前值 + 未恢复告警数")
    public Result<OverviewResponse> overview() {
        return Result.success(OverviewResponse.from(metricQueryService.overview(TenantContext.requireId())));
    }

    /**
     * 指标序列（端点 2）。
     *
     * @param serverId    服务器标识
     * @param kind        指标码
     * @param dimension   维度（仅「按挂载点 / 网卡 / 设备」的指标需要）
     * @param from        起始（含），缺省为 {@code to - 24h}
     * @param to          结束（不含），缺省为「现在」
     * @param maxPoints   目标点数上限（与 {@code granularity} <strong>互斥</strong>）
     * @param granularity 指定档位（与 {@code maxPoints} <strong>互斥</strong>）
     * @return 序列
     */
    @GetMapping("/servers/{serverId}/metrics")
    @RequiresPermission("monitor:view")
    @Operation(summary = "指标序列（服务端按 maxPoints 选档）")
    public Result<MetricSeriesResponse> series(
            @PathVariable long serverId,
            @RequestParam String kind,
            @RequestParam(required = false) String dimension,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                    Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                    Instant to,
            @RequestParam(required = false) Integer maxPoints,
            @RequestParam(required = false) String granularity) {
        Instant effectiveTo = to == null ? Instant.now() : to;
        Instant effectiveFrom = from == null ? effectiveTo.minus(DEFAULT_WINDOW) : from;
        return Result.success(MetricSeriesResponse.from(metricQueryService.series(
                TenantContext.requireId(),
                serverId,
                parseKind(kind),
                dimension,
                effectiveFrom,
                effectiveTo,
                maxPoints,
                granularity == null ? null : parseGranularity(granularity))));
    }

    /**
     * 最新一份样本（端点 3，<strong>原样，不聚合</strong>）。
     *
     * @param serverId 服务器标识
     * @return 最新样本；⚠️ <strong>从未采过时 {@code data} 为 {@code null}</strong>
     *     （不是 404 —— 「没有数据」是正常结果）
     */
    @GetMapping("/servers/{serverId}/latest")
    @RequiresPermission("monitor:view")
    @Operation(summary = "该服务器最新一份样本（原样，不聚合）")
    public Result<LatestSampleResponse> latest(@PathVariable long serverId) {
        return Result.success(
                metricQueryService
                        .latest(TenantContext.requireId(), serverId)
                        .map(LatestSampleResponse::from)
                        .orElse(null));
    }

    /**
     * 指标清单（端点 4）。
     *
     * @return 全部指标（码 / 单位 / 聚合方式 / 是否需要维度）
     */
    @GetMapping("/metric-kinds")
    @RequiresPermission("monitor:view")
    @Operation(summary = "可选指标清单 + 单位与聚合方式（前端不硬编码）")
    public Result<List<MetricKindResponse>> metricKinds() {
        return Result.success(
                metricQueryService.metricKinds().stream().map(MetricKindResponse::from).toList());
    }

    /**
     * 解析指标码。
     *
     * <p>⚠️ <strong>不用 {@code valueOf}</strong>：它抛 {@code IllegalArgumentException}，
     * 那会被通用异常处理器变成 <strong>500</strong>
     * （{@code MEMORY.md} 4.6：客户端错误报成「服务器内部错误」会污染 5xx 告警）。
     *
     * @param raw 指标码
     * @return 指标
     * @throws NexoraException 未知指标（→ 400）
     */
    private static MetricKind parseKind(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(MonitorErrorCode.MONITOR_METRIC_QUERY_INVALID, "指标不可为空");
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (MetricKind kind : MetricKind.values()) {
            if (kind.code().equals(normalized)) {
                return kind;
            }
        }
        throw new NexoraException(
                MonitorErrorCode.MONITOR_METRIC_QUERY_INVALID, "未知指标：" + raw);
    }

    /**
     * 解析档位。
     *
     * @param raw 档位名
     * @return 档位
     * @throws NexoraException 未知档位（→ 400）
     */
    private static Granularity parseGranularity(String raw) {
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (Granularity granularity : Granularity.values()) {
            if (granularity.name().equals(normalized)) {
                return granularity;
            }
        }
        throw new NexoraException(
                MonitorErrorCode.MONITOR_METRIC_QUERY_INVALID, "未知档位：" + raw);
    }
}
