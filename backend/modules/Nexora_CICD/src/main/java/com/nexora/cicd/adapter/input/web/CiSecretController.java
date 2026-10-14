package com.nexora.cicd.adapter.input.web;

import com.nexora.cicd.adapter.input.web.dto.SaveSecretRequest;
import com.nexora.cicd.adapter.input.web.dto.SecretResponse;
import com.nexora.cicd.application.SecretCommandService;
import com.nexora.cicd.application.SecretQueryService;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 秘密端点（{@code 04} §2.5 的端点 21–23：列表 / 新建轮换 / 删除）。
 *
 * <h2>⚠️⚠️ write-only 的完整闭环</h2>
 * <ul>
 *   <li>列表**只有键名 + 轮换号 + 更新时间**（响应 DTO 里没有值字段）；</li>
 *   <li>写入要 {@code confirmed}（428——{@code 04} §一 的 11 处之一）；删除也要；</li>
 *   <li>明文只在请求体里存在一瞬（服务层加密后即丢）。</li>
 * </ul>
 */
@Tag(name = "CI/CD 秘密", description = "流水线秘密（write-only，永不回显）")
@RestController
@RequestMapping("/api/v1/ci/secrets")
public class CiSecretController {

    private final SecretQueryService queryService;

    private final SecretCommandService commandService;

    private final CurrentOperatorResolver operatorResolver;

    /**
     * 构造。
     *
     * @param queryService     读服务
     * @param commandService   写服务
     * @param operatorResolver 当前操作人解析器（Core）
     */
    public CiSecretController(
            SecretQueryService queryService,
            SecretCommandService commandService,
            CurrentOperatorResolver operatorResolver) {
        this.queryService = queryService;
        this.commandService = commandService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 秘密列表（端点 21——**无值**）。
     *
     * @param pipelineId 作用域筛选（可空 = 不过滤）
     * @param page       页码（从 1 开始）
     * @param pageSize   每页条数
     * @return 分页结果
     */
    @GetMapping
    @RequiresPermission("ci:pipeline:view")
    @Operation(summary = "秘密列表（只有键名 / 轮换号 / 更新时间——无任何值）")
    public Result<PageResult<SecretResponse>> list(
            @RequestParam(required = false) Long pipelineId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        SecretQueryService.SecretPage slice =
                queryService.listSecrets(TenantContext.requireId(), pipelineId, page, pageSize);
        return Result.success(PageResult.of(
                slice.records().stream().map(SecretResponse::from).toList(),
                slice.page(), slice.pageSize(), slice.total()));
    }

    /**
     * 新建 / 轮换秘密（端点 22——**write-only**；428）。
     *
     * @param request 请求
     * @return 秘密元数据（无值）
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("ci:secret:manage")
    @Operation(summary = "新建 / 轮换秘密（值无法再取回；同键再建 = 轮换）")
    public Result<SecretResponse> save(@Valid @RequestBody SaveSecretRequest request) {
        return Result.success(SecretResponse.from(commandService.saveSecret(
                TenantContext.requireId(), request.toCommand(), operatorResolver.resolve(), Instant.now())));
    }

    /**
     * 删除秘密（端点 23——428：「使用该键的脚本步骤会拿不到值」）。
     *
     * @param id        标识
     * @param confirmed 二次确认
     * @return 空成功
     */
    @DeleteMapping("/{id}")
    @RequiresPermission("ci:secret:manage")
    @Operation(summary = "删除秘密（使用该键的步骤会失败）")
    public Result<Void> delete(
            @PathVariable long id, @RequestParam(required = false) Boolean confirmed) {
        commandService.deleteSecret(
                TenantContext.requireId(), id, confirmed, operatorResolver.resolve());
        return Result.success(null);
    }
}
