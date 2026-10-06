package com.nexora.server.adapter.input.web;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.server.adapter.input.web.dto.ServerCommandLogResponse;
import com.nexora.server.adapter.input.web.dto.ServerMetricSampleResponse;
import com.nexora.server.adapter.input.web.dto.ServerPortResponse;
import com.nexora.server.application.ServerObservationQueryService;
import com.nexora.server.domain.repository.ServerCommandLogRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 服务器观测接口（端口 / 指标 / 命令历史）。
 *
 * <p>对应 {@code 04-api-contract.md} §1.1 端点 11–12 与 §1.4 端点 27。
 *
 * <h2>⚠️ 没有「手动触发采集」的端点</h2>
 * <p>契约 §六：采集由<strong>心跳任务</strong>驱动，不提供手动触发。
 * 那会让「谁在什么时候采的」变得模糊，而<strong>指标的价值在于等间隔</strong>。
 *
 * <h2>⚠️ 时间参数用字符串解析，不用 {@code Instant} 直接绑定</h2>
 * <p>Spring 的 {@code Instant} 绑定依赖注册的转换器与格式约定 ——
 * 一旦不匹配，用户拿到的是<strong>框架的 400</strong>，
 * 与平台的 {@code Result} 形状不一致。
 * 这里显式解析 ISO-8601，失败时给<strong>本平台的 400</strong>。
 */
@Tag(name = "服务器观测", description = "端口、指标与命令历史")
@RestController
@RequestMapping("/api/v1")
public class ServerObservationController {

    /** {@code from} 缺省时的回看窗口。 */
    private static final Duration DEFAULT_WINDOW = Duration.ofHours(1);

    private final ServerObservationQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param queryService 观测读用例
     */
    public ServerObservationController(ServerObservationQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 监听端口列表。
     *
     * @param serverId 服务器标识
     * @return 端口列表
     */
    @Operation(summary = "查询服务器监听端口")
    @RequiresPermission("server:view")
    @GetMapping("/servers/{serverId}/ports")
    public Result<List<ServerPortResponse>> ports(@PathVariable long serverId) {
        return Result.success(queryService.ports(serverId).stream()
                .map(ServerPortResponse::from)
                .toList());
    }

    /**
     * 指标样本（曲线用）。
     *
     * <p>⚠️ 窗口超过 7 天时<strong>夹紧到 7 天</strong>（不报错）——
     * 拒绝会让用户看到一个 400 却不知道上限是多少。
     *
     * @param serverId 服务器标识
     * @param from     起始时间（ISO-8601），可为 {@code null}（默认 1 小时前）
     * @param to       结束时间（ISO-8601），可为 {@code null}（默认现在）
     * @return 样本列表（按时间升序）
     */
    @Operation(summary = "查询服务器指标样本")
    @RequiresPermission("server:view")
    @GetMapping("/servers/{serverId}/metrics")
    public Result<List<ServerMetricSampleResponse>> metrics(
            @PathVariable long serverId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        Instant end = instantOf(to, Instant.now());
        Instant start = instantOf(from, end.minus(DEFAULT_WINDOW));
        if (start.isAfter(end)) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "起始时间不能晚于结束时间");
        }
        return Result.success(queryService.metrics(serverId, start, end).stream()
                .map(ServerMetricSampleResponse::from)
                .toList());
    }

    /**
     * 命令历史（<strong>倒序，最近的在前</strong>）。
     *
     * <p>⚠️ 返回的记录<strong>不含命令全文</strong> ——
     * 只有 SHA-256（可比对）与脱敏摘要（可读）。
     * 那是库层的约束（{@code 03-database-design} §3.7），不是本层的处理。
     *
     * @param serverId   服务器标识
     * @param pageNumber 页码，从 1 开始
     * @param pageSize   每页条数
     * @return 分页结果
     */
    @Operation(summary = "查询服务器命令历史")
    @RequiresPermission("server:view")
    @GetMapping("/servers/{serverId}/commands")
    public Result<PageResult<ServerCommandLogResponse>> commandHistory(
            @PathVariable long serverId,
            @RequestParam(defaultValue = "1") int pageNumber,
            @RequestParam(defaultValue = "20") int pageSize) {
        PageSlice<ServerCommandLogRepository.CommandLogView> slice =
                queryService.commandHistory(serverId, pageNumber, pageSize);
        return Result.success(PageResult.of(
                slice.items().stream().map(ServerCommandLogResponse::from).toList(),
                slice.pageNumber(), slice.pageSize(), slice.total()));
    }

    /**
     * 解析 ISO-8601 时间。
     *
     * @param value        文本，可为 {@code null}
     * @param defaultValue 缺省值
     * @return 时间
     * @throws NexoraException 格式非法（400）
     */
    private static Instant instantOf(String value, Instant defaultValue) {
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return Instant.parse(value.trim());
        } catch (DateTimeParseException ex) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "时间格式非法（需 ISO-8601，如 2026-10-03T00:00:00Z）：" + value, ex);
        }
    }
}
