package com.nexora.monitor.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.monitor.adapter.input.web.dto.ContainerMetricsResponse;
import com.nexora.monitor.application.ContainerQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 容器指标端点（{@code 04-api-contract} §2.6 的端点 15，{@code 00-scope} D5）。
 *
 * <h2>⚠️ 它是本模块<u>唯一</u>「实时抓取」的读端点</h2>
 * <p>其余读端点都读<strong>本模块或 M10 的库</strong>；本端点每次调用都<strong>实时</strong>
 * 去目标机的 cAdvisor 抓两次（算速率）——⚠️ 一次调用约 2 秒，且
 * <strong>目标机不在线时会等待到超时</strong>（{@code 01} D111 的已知代价）。
 *
 * <h2>⚠️ 「采不到」是 200 + 降级，不是 4xx/5xx</h2>
 * <p>没人部署 cAdvisor 是完全正常的状态 —— 见 {@link ContainerQueryService}。
 * 前端<strong>必须</strong>看 {@code degradations} 才能区分「没有容器」与「采不到」。
 */
@RestController
@RequestMapping("/api/v1/monitor")
@Tag(name = "监控容器", description = "服务器上的容器实时指标（cAdvisor）")
public class MonitorContainerController {

    private final ContainerQueryService containerQueryService;

    /**
     * 构造。
     *
     * @param containerQueryService 容器查询服务
     */
    public MonitorContainerController(ContainerQueryService containerQueryService) {
        this.containerQueryService = containerQueryService;
    }

    /**
     * 一台服务器上的容器实时指标。
     *
     * @param serverId 服务器标识
     * @return 容器列表（cAdvisor 不可达时为空 + 降级记录）
     */
    @GetMapping("/servers/{serverId}/containers")
    @RequiresPermission("monitor:view")
    @Operation(summary = "容器实时指标（实时抓 cAdvisor，不落库；采不到时降级为 200 + 空列表）")
    public Result<ContainerMetricsResponse> containers(@PathVariable long serverId) {
        ContainerQueryService.ContainerView view = containerQueryService.query(serverId);
        return Result.success(
                ContainerMetricsResponse.from(view.containers()), view.degradations());
    }
}
