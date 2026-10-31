package com.nexora.ai.adapter.input.web;

import com.nexora.ai.application.AiQueryService;
import com.nexora.ai.application.AiRequests;
import com.nexora.ai.application.AiViews;
import com.nexora.ai.application.ProviderCommandService;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Provider 端点（{@code 04} §2.1 的 3 条）。
 *
 * <h2>⚠️⚠️ 写端点是<b>平台级</b>权限（{@code ai:platform:manage}），租户角色没有</h2>
 * <p>2026-10-31（O-58）实测：本控制器原用 {@code ai:manage}，而 {@code ai:manage} 被
 * {@code TENANT_COMMON_CROSS} 的 {@code "ai:"} 前缀一起授给了租户所有者 ——
 * 于是租户 1 的 {@code TENANT_OWNER} 调 {@code POST /ai/providers} 直接 <b>201</b>，
 * 写进平台级表（{@code tenant_id = 0}）。
 * <p>provider 是<b>平台资源</b>（{@code base_url} 决定全部租户的数据发给谁），
 * 因此写端点只认 {@code ai:platform:manage}（只注册进 {@code PLATFORM_ADMIN}）；
 * 读端点仍是 {@code ai:view}，租户可看（成本透明）。
 *
 * <h2>⚠️⚠️ 响应里<b>没有</b> {@code apiKey}</h2>
 * <p>{@link AiViews.ProviderView} 的分量里根本没有它（不是「有但不填」）——
 * 连掩码都不给：掩码泄露长度与前缀，且会诱导「回显式编辑」（把掩码当值提交 → 覆盖真密钥）。
 *
 * <h2>⚠️ 没有 DELETE</h2>
 * <p>停用就够了：历史 {@code ai_invocation} 里存了 provider 的 code/model **快照**，
 * 但删掉 provider 会让「当时用的 baseUrl」永久丢失（{@code MEMORY.md} 4.14）。
 */
@Tag(name = "AI 模型配置", description = "平台级 Provider（base_url / 模型 / 密钥）")
@RestController
@RequestMapping("/api/v1/ai/providers")
public class AiProviderController {

    private final AiQueryService queryService;

    private final ProviderCommandService commandService;

    /**
     * 构造。
     *
     * @param queryService   读服务
     * @param commandService 写服务
     */
    public AiProviderController(
            AiQueryService queryService, ProviderCommandService commandService) {
        this.queryService = queryService;
        this.commandService = commandService;
    }

    /**
     * 列表（端点 1）。
     *
     * @return 列表
     */
    @GetMapping
    @RequiresPermission("ai:view")
    @Operation(summary = "模型配置列表（⚠️ 不含密钥，只有 hasApiKey）")
    public Result<List<AiViews.ProviderView>> list() {
        return Result.success(queryService.providers());
    }

    /**
     * 建 provider（端点 2 —— 201）。
     *
     * @param request 请求
     * @return 视图
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("ai:platform:manage")
    @Operation(summary = "建模型配置（⚠️ 高危：baseUrl 决定数据发给谁）")
    public Result<AiViews.ProviderView> create(
            @RequestBody AiRequests.SaveProvider request) {
        return Result.success(commandService.create(request, Instant.now()));
    }

    /**
     * 改 provider（端点 3）。
     *
     * @param id      标识
     * @param request 请求（`version` / `confirmed` 必填）
     * @return 视图
     */
    @PatchMapping("/{id}")
    @RequiresPermission("ai:platform:manage")
    @Operation(summary = "改模型配置（⚠️ 密钥缺省=不改、空串=清空）")
    public Result<AiViews.ProviderView> update(
            @PathVariable long id, @RequestBody AiRequests.UpdateProvider request) {
        return Result.success(commandService.update(id, request, Instant.now()));
    }
}
