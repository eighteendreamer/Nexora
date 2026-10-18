package com.nexora.deployment.adapter.input.web;

import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.deployment.adapter.input.web.dto.SaveTargetRequest;
import com.nexora.deployment.adapter.input.web.dto.TargetResponse;
import com.nexora.deployment.adapter.input.web.dto.UpdateTargetRequest;
import com.nexora.deployment.application.DeployTargetCommandService;
import com.nexora.deployment.application.DeployTargetQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 部署目标端点（{@code 04} §2.2 的端点 4–8：列表 / 新建 / 详情 / 修改 / 软删）。
 *
 * <h2>⚠️ 三个写端点全是高危</h2>
 * <p>写目标 = 定义「在目标机上跑什么命令」（{@code deployment:config:manage}）——
 * 与 M14 的 YAML 同级。{@code confirmed} 的判定在服务层（缺 → 428）。
 *
 * <h2>⚠️ M10 不可用 → 200 + degradations</h2>
 * <p>{@code serverName} 为空，列表照常返回（读可降级 —— {@code MEMORY.md} 4.3）。
 */
@Tag(name = "部署目标", description = "服务器 + 目录 + 五段命令 + 健康检查")
@RestController
@RequestMapping("/api/v1/deployment/targets")
public class DeployTargetController {

    private final DeployTargetQueryService queryService;

    private final DeployTargetCommandService commandService;

    /**
     * 构造。
     *
     * @param queryService   读服务
     * @param commandService 写服务
     */
    public DeployTargetController(
            DeployTargetQueryService queryService, DeployTargetCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 目标列表（端点 4）。
     *
     * @param environmentId 环境（可空 = 全部）
     * @param page          页码（从 1 开始）
     * @param pageSize      每页条数
     * @return 分页结果
     */
    @GetMapping
    @RequiresPermission("deployment:view")
    @Operation(summary = "部署目标列表（含环境名与服务器名）")
    public Result<PageResult<TargetResponse>> list(
            @RequestParam(required = false) Long environmentId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        DeployTargetQueryService.TargetPage slice =
                queryService.page(TenantContext.requireId(), environmentId, page, pageSize);
        PageResult<TargetResponse> pageResult = PageResult.of(
                slice.page().records().stream().map(TargetResponse::from).toList(),
                slice.page().page(),
                slice.page().pageSize(),
                slice.page().total());
        if (slice.degraded()) {
            return Result.success(pageResult, List.of(Degradation.of(
                    "server",
                    "DEPLOY_SERVER_NAME_UNAVAILABLE",
                    "服务器模块当前不可用——服务器名称未取得（不影响其它信息）")));
        }
        return Result.success(pageResult);
    }

    /**
     * 新建目标（端点 5 —— 201）。
     *
     * @param request 请求
     * @return 目标
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("deployment:config:manage")
    @Operation(summary = "新建部署目标（⚠️ 高危：定义在目标机执行什么命令）")
    public Result<TargetResponse> create(@RequestBody SaveTargetRequest request) {
        return Result.success(TargetResponse.from(
                commandService.create(TenantContext.requireId(), request.toCommand(), Instant.now())));
    }

    /**
     * 目标详情（端点 6 —— 五段命令全文）。
     *
     * @param id 标识
     * @return 目标
     */
    @GetMapping("/{id}")
    @RequiresPermission("deployment:view")
    @Operation(summary = "部署目标详情（五段命令全文）")
    public Result<TargetResponse> detail(@PathVariable long id) {
        return Result.success(TargetResponse.from(
                queryService.detail(TenantContext.requireId(), id)));
    }

    /**
     * 修改目标（端点 7）。
     *
     * @param id      标识
     * @param request 请求（`version` 必填）
     * @return 目标
     */
    @PatchMapping("/{id}")
    @RequiresPermission("deployment:config:manage")
    @Operation(summary = "修改部署目标（命令 / 目录 / 健康检查 / 启停）")
    public Result<TargetResponse> update(
            @PathVariable long id, @RequestBody UpdateTargetRequest request) {
        return Result.success(TargetResponse.from(commandService.update(
                TenantContext.requireId(), id, request.toCommand(), Instant.now())));
    }

    /**
     * 软删目标（端点 8 —— ⚠️ {@code version} 与 {@code confirmed} 走 **query**）。
     *
     * @param id        标识
     * @param version   期望版本
     * @param confirmed 二次确认
     * @return 空成功
     */
    @DeleteMapping("/{id}")
    @RequiresPermission("deployment:config:manage")
    @Operation(summary = "删除部署目标（软删；发布历史保留）")
    public Result<Void> delete(
            @PathVariable long id,
            @RequestParam Long version,
            @RequestParam(required = false) Boolean confirmed) {
        commandService.softDelete(TenantContext.requireId(), id, version, confirmed, Instant.now());
        return Result.success(null);
    }
}
