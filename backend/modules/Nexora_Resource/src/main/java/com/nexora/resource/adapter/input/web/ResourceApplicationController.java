package com.nexora.resource.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.resource.application.ResourceQueryService;
import com.nexora.resource.application.query.ResourceViews.ApplicationView;
import com.nexora.resource.adapter.input.web.dto.ConfirmLinkRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 「应用 → 项目」关联端点（{@code 04-api-contract} §2.3 的 2 个）。
 *
 * <h2>⚠️⚠️ 这两个端点写的是<u>用户的决定</u></h2>
 * <p>「平台的建议」<strong>不落库</strong>（{@code 02-domain-model} §3.1）——
 * 它是读时现算的纯函数结果。
 * <p>因此「用户的决定 vs 平台的推断」是<strong>结构性的</strong>区分：
 * <strong>存下来的 = 用户的决定；算出来的 = 平台的推断。</strong>
 *
 * <h2>⚠️ {@code version} 是必填的</h2>
 * <p>{@code ResourceApplication} 是<strong>真聚合</strong> ——
 * 两个用户同时确认不同项目时，后一个应当收到 <strong>409</strong> 而不是<strong>静默覆盖</strong>。
 *
 * <h2>⚠️ 取消关联 = 把两个字段<u>一起清空</u></h2>
 * <p>不变式 3 要求 {@code projectId} 与 {@code confirmedAt} 同生共死。
 * <p>⚠️ 「我确认它<strong>不属于任何项目</strong>」这个语义<strong>在 v1 不表达</strong>
 * （要表达它需要额外一列，{@code 02-domain-model} §3.1 的代价表）。
 */
@Tag(name = "资源应用", description = "应用与项目的关联")
@RestController
@RequestMapping("/api/v1/resource-applications")
public class ResourceApplicationController {

    private final ResourceQueryService queryService;

    /**
     * 构造。
     *
     * @param queryService 读服务（**写操作也在它上面** —— 见类注释）
     */
    public ResourceApplicationController(ResourceQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 确认关联到某个项目。
     *
     * @param applicationId 应用标识
     * @param request       请求体（含 {@code projectId} 与 {@code version}）
     * @return 更新后的应用视图
     */
    @PutMapping("/{applicationId}/project")
    @RequiresPermission("resource:link")
    @Operation(summary = "确认「应用 → 项目」的关联")
    public Result<ApplicationView> confirm(
            @PathVariable long applicationId, @Valid @RequestBody ConfirmLinkRequest request) {
        return Result.success(
                queryService.confirmLink(applicationId, request.projectId(), request.version()));
    }

    /**
     * 取消关联。
     *
     * @param applicationId 应用标识
     * @param version       乐观锁版本
     * @return 更新后的应用视图（**含重新出现的建议**）
     */
    @DeleteMapping("/{applicationId}/project")
    @RequiresPermission("resource:link")
    @Operation(summary = "取消「应用 → 项目」的关联")
    public Result<ApplicationView> unlink(
            @PathVariable long applicationId, @RequestParam Long version) {
        return Result.success(queryService.unlink(applicationId, version));
    }
}
