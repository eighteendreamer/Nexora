package com.nexora.resource.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.resource.application.OperationExecutor.OperationOutcome;
import com.nexora.resource.application.ResourceOperationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 服务器级资源操作端点（{@code 04-api-contract} §2.5 的 clean）。
 *
 * <h2>⚠️⚠️ 为什么单独一个控制器</h2>
 * <p>它的路径是 {@code /servers/{id}/clean} 而不是
 * {@code /resource-containers/{id}/…} —— <strong>它不针对某一个容器</strong>，
 * 而是「这台机器上所有未使用的镜像 / 容器 / 网络」。
 * <p>⚠️ 把它放进 {@code ResourceContainerController} 会让那个类里
 * 混进一条<strong>路径前缀都不同</strong>的端点，而读代码的人会以为它是容器级的。
 *
 * <h2>⚠️⚠️ 清理是<u>两层</u>确认</h2>
 * <ol>
 *   <li><strong>策略层</strong>：{@code docker system prune} 已经在 M10 的
 *       {@code CommandPolicy} 里（§58 明列，{@code CONFIRM}）——
 *       因此它<strong>自动获得</strong>二次确认，<strong>M11 一行策略代码都不用写</strong>；</li>
 *   <li><strong>业务层</strong>：{@code confirmed} 必填 ——
 *       前者是「防手滑」，后者是「让用户明确知道要删什么」。</li>
 * </ol>
 *
 * <h2>⚠️ 命令必须带 {@code -f}</h2>
 * <p>不加 {@code -f} 时 {@code docker system prune} 会<strong>等交互式确认</strong>，
 * 而我们的命令<strong>没有 TTY → 挂死直到超时</strong>。
 */
@Tag(name = "资源清理", description = "服务器级的资源清理")
@RestController
@RequestMapping("/api/v1/servers")
public class ServerResourceOperationController {

    private final ResourceOperationService operationService;

    /**
     * 构造。
     *
     * @param operationService 操作服务
     */
    public ServerResourceOperationController(ResourceOperationService operationService) {
        this.operationService = operationService;
    }

    /**
     * 清理未使用的镜像 / 容器 / 网络（**不可逆**，需二次确认）。
     *
     * @param serverId  服务器标识
     * @param confirmed 必须为 {@code true}，否则 428
     * @return 结果
     */
    @PostMapping("/{serverId}/clean")
    @RequiresPermission("resource:clean")
    @Operation(summary = "清理未使用的镜像 / 容器 / 网络（不可逆，需二次确认）")
    public Result<OperationOutcome> clean(
            @PathVariable long serverId,
            @RequestParam(required = false) Boolean confirmed) {
        return Result.success(operationService.clean(serverId, confirmed));
    }
}
