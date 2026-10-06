package com.nexora.resource.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.resource.application.OperationExecutor.OperationOutcome;
import com.nexora.resource.application.ResourceOperationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 容器操作端点（{@code 04-api-contract} §2.4 的 7 个）。
 *
 * <h2>⚠️⚠️ 这些端点是<u>同步</u>的（与发现相反）</h2>
 * <p>一次操作 = <strong>1 条命令</strong>（{@code docker stop X}）≈ 1–2 秒，
 * 超时 30 秒 —— <strong>远小于反向代理的默认 60 秒</strong>。
 * <p>因此同步返回即可；用户点了「停止」就想看到结果，而不是先去轮询。
 *
 * <p><strong>判据（{@code 04-api-contract} §1.4）：同步还是异步，看「耗时上限会不会超过基础设施的超时」</strong> ——
 * 发现（120s &gt; 60s）异步，操作（30s &lt; 60s）同步。
 *
 * <h2>⚠️⚠️ 路径里的 {@code containerId} 是<u>行 id</u>，不是 Docker 的 64 位 id</h2>
 * <p>理由：Docker 的 id 在 URL 里很长且<strong>在审计里读不出是什么</strong>；
 * 行 id 短且<strong>能反查名字</strong>。
 * <p>⚠️ 这与「拼命令用容器名」**不矛盾** —— 那是<strong>拼命令</strong>的问题，
 * 这是 <strong>URL</strong> 的问题。**两个问题，两个答案。**
 *
 * <h2>⚠️ 命令失败是 502 而不是 500</h2>
 * <p>失败的是<strong>被管的机器</strong>（上游），不是平台自己 ——
 * 500 会让用户以为「平台坏了」，而实际是「那台机器上那个容器不见了」。
 */
@Tag(name = "资源容器", description = "容器的启动、停止、重建与查看")
@RestController
@RequestMapping("/api/v1/resource-containers")
public class ResourceContainerController {

    private final ResourceOperationService operationService;

    /**
     * 构造。
     *
     * @param operationService 操作服务
     */
    public ResourceContainerController(ResourceOperationService operationService) {
        this.operationService = operationService;
    }

    /**
     * 启动容器。
     *
     * @param containerId 容器行标识
     * @return 结果
     */
    @PostMapping("/{containerId}/start")
    @RequiresPermission("resource:container:start")
    @Operation(summary = "启动容器")
    public Result<OperationOutcome> start(@PathVariable long containerId) {
        return Result.success(operationService.start(containerId));
    }

    /**
     * 停止容器（**会中断服务**）。
     *
     * @param containerId 容器行标识
     * @return 结果
     */
    @PostMapping("/{containerId}/stop")
    @RequiresPermission("resource:container:stop")
    @Operation(summary = "停止容器（会中断服务）")
    public Result<OperationOutcome> stop(@PathVariable long containerId) {
        return Result.success(operationService.stop(containerId));
    }

    /**
     * 重启容器（**会中断服务**）。
     *
     * @param containerId 容器行标识
     * @return 结果
     */
    @PostMapping("/{containerId}/restart")
    @RequiresPermission("resource:container:restart")
    @Operation(summary = "重启容器（会中断服务）")
    public Result<OperationOutcome> restart(@PathVariable long containerId) {
        return Result.success(operationService.restart(containerId));
    }

    /**
     * 删除容器（**不可逆**，需二次确认）。
     *
     * <p>⚠️ {@code confirmed} 走 <strong>query</strong> ——
     * 部分客户端与代理<strong>会丢弃 {@code DELETE} 的 body</strong>。
     *
     * @param containerId 容器行标识
     * @param confirmed   必须为 {@code true}，否则 428
     * @return 结果
     */
    @DeleteMapping("/{containerId}")
    @RequiresPermission("resource:container:remove")
    @Operation(summary = "删除容器（不可逆，需二次确认）")
    public Result<OperationOutcome> remove(
            @PathVariable long containerId,
            @RequestParam(required = false) Boolean confirmed) {
        return Result.success(operationService.remove(containerId, confirmed));
    }

    /**
     * 重建容器（**仅 Compose 容器**，需二次确认）。
     *
     * @param containerId 容器行标识
     * @param confirmed   必须为 {@code true}，否则 428
     * @return 结果
     */
    @PostMapping("/{containerId}/rebuild")
    @RequiresPermission("resource:container:rebuild")
    @Operation(summary = "重建容器（仅 Compose 容器，需二次确认）")
    public Result<OperationOutcome> rebuild(
            @PathVariable long containerId,
            @RequestParam(required = false) Boolean confirmed) {
        return Result.success(operationService.rebuild(containerId, confirmed));
    }

    /**
     * 查看日志（**原样返回，不脱敏**）。
     *
     * @param containerId 容器行标识
     * @param tail        取最后多少行（默认 200，上限 2000）
     * @return 结果（{@code stdout} 是日志）
     */
    @GetMapping("/{containerId}/logs")
    @RequiresPermission("resource:container:logs")
    @Operation(summary = "容器日志（原样返回）")
    public Result<OperationOutcome> logs(
            @PathVariable long containerId, @RequestParam(required = false) Integer tail) {
        return Result.success(operationService.logs(containerId, tail));
    }

    /**
     * 查看详情（{@code docker inspect}，**原样透传**）。
     *
     * @param containerId 容器行标识
     * @return 结果（{@code stdout} 是原始 JSON）
     */
    @GetMapping("/{containerId}/inspect")
    @RequiresPermission("resource:container:inspect")
    @Operation(summary = "容器详情（docker inspect 原样透传）")
    public Result<OperationOutcome> inspect(@PathVariable long containerId) {
        return Result.success(operationService.inspect(containerId));
    }
}
