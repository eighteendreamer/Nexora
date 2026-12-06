package com.nexora.monitor.adapter.input.web;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.monitor.adapter.input.web.dto.AlertEventResponse;
import com.nexora.monitor.adapter.input.web.dto.AlertResponse;
import com.nexora.monitor.adapter.input.web.dto.SilenceAlertRequest;
import com.nexora.monitor.application.AlertCommandService;
import com.nexora.monitor.application.AlertQueryService;
import com.nexora.monitor.domain.MonitorErrorCode;
import com.nexora.monitor.domain.model.AlertSeverity;
import com.nexora.monitor.domain.model.AlertState;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Locale;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 告警端点（{@code 04-api-contract} §2.4 的端点 10–12）。
 *
 * <h2>⚠️⚠️ 11 / 12 用 {@code POST} 而不是 {@code PATCH}</h2>
 * <p>它们是<strong>动作</strong>（与 M20 的 {@code /read} 同一形态），
 * 且<strong>不改资源本身的可编辑字段</strong> —— {@code PATCH} 语义上要求「部分修改资源」。
 *
 * <h2>⚠️ 权限点是 {@code monitor:alert:handle}，而<u>两个动作必须分开</u></h2>
 * <p>它们<strong>同属一个权限点</strong>（「谁能处理告警」），但在<strong>契约上必须分开</strong>：
 * 合成一个「已处理」会让「<strong>我看到了但还没修</strong>」
 * <strong>静默地停止后续通知</strong> —— 而那正是<strong>漏掉告警</strong>的常见原因
 * （{@code MEMORY.md} 1.8：权限相同 ≠ 语义相同）。
 */
@Tag(name = "监控告警", description = "告警列表、确认、静默")
@RestController
@RequestMapping("/api/v1/monitor/alerts")
public class MonitorAlertController {

    private final AlertQueryService alertQueryService;
    private final AlertCommandService alertCommandService;

    /**
     * 构造。
     *
     * @param alertQueryService   查询服务
     * @param alertCommandService 命令服务
     */
    public MonitorAlertController(
            AlertQueryService alertQueryService, AlertCommandService alertCommandService) {
        this.alertQueryService = alertQueryService;
        this.alertCommandService = alertCommandService;
    }

    /**
     * 告警列表（端点 10）。
     *
     * @param state    状态过滤（可选）
     * @param severity 级别过滤（可选）
     * @param page     页码（从 1 开始）
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @GetMapping
    @RequiresPermission("monitor:view")
    @Operation(summary = "告警列表（可按状态 / 级别过滤）")
    public Result<PageResult<AlertResponse>> list(
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String severity,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        var slice = alertQueryService.list(
                state == null ? null : parse(state, AlertState.class, "告警状态"),
                severity == null ? null : parse(severity, AlertSeverity.class, "告警级别"),
                page,
                pageSize);
        return Result.success(PageResult.of(
                slice.items().stream()
                        .map(view -> AlertResponse.from(view.alert(), view.rule()))
                        .toList(),
                slice.total(),
                slice.pageNumber(),
                slice.pageSize()));
    }

    /**
     * 静默（端点 11）。
     *
     * @param id      告警标识
     * @param request 静默时长
     * @return 更新后的告警
     */
    @PostMapping("/{id}/silence")
    @RequiresPermission("monitor:alert:handle")
    @Operation(summary = "静默一段时间（⚠️ 它**改变**通知行为）")
    public Result<AlertResponse> silence(
            @PathVariable long id, @Valid @RequestBody SilenceAlertRequest request) {
        // ⚠️ 静默**不**改状态机 —— 「我让它别响」不是「问题解决了」。
        return Result.success(AlertResponse.from(
                alertCommandService.silence(id, request.minutes()), null));
    }

    /**
     * 确认（端点 12）。
     *
     * <p>⚠️ 它<strong>不</strong>改变通知行为 —— 沉默期外仍会通知。
     *
     * @param id 告警标识
     * @return 更新后的告警
     */
    @PostMapping("/{id}/ack")
    @RequiresPermission("monitor:alert:handle")
    @Operation(summary = "确认「我看到了」（⚠️ 它**不**改变通知行为）")
    public Result<AlertResponse> acknowledge(@PathVariable long id) {
        return Result.success(AlertResponse.from(alertCommandService.acknowledge(id), null));
    }

    /**
     * 告警历史轨迹（端点 13：按发生时刻倒序返回 FIRED / RESOLVED / ACKNOWLEDGED / SILENCED）。
     *
     * @param id    告警标识
     * @param limit 最大返回条数（默认 50，上限 200）
     * @return 历史事件列表
     */
    @GetMapping("/{id}/events")
    @RequiresPermission("monitor:view")
    @Operation(summary = "告警历史事件轨迹（触发 / 恢复 / 确认 / 静默）")
    public Result<List<AlertEventResponse>> events(
            @PathVariable long id, @RequestParam(defaultValue = "50") int limit) {
        return Result.success(alertQueryService.listEvents(id, limit).stream()
                .map(AlertEventResponse::from)
                .toList());
    }

    /**
     * 解析枚举。
     *
     * @param raw   原始取值
     * @param type  枚举类型
     * @param label 中文字段名
     * @param <E>   枚举类型
     * @return 枚举值
     * @throws NexoraException 取值非法（→ 400）
     */
    private static <E extends Enum<E>> E parse(String raw, Class<E> type, String label) {
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (E candidate : type.getEnumConstants()) {
            if (candidate.name().equals(normalized)) {
                return candidate;
            }
        }
        throw new NexoraException(
                MonitorErrorCode.MONITOR_METRIC_QUERY_INVALID, "未知" + label + "：" + raw);
    }
}
