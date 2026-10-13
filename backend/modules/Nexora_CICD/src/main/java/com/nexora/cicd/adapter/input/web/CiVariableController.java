package com.nexora.cicd.adapter.input.web;

import com.nexora.cicd.adapter.input.web.dto.SaveVariableRequest;
import com.nexora.cicd.adapter.input.web.dto.VariableResponse;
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
 * 变量端点（{@code 04} §2.5 的端点 18–20：列表 / 新建更新 / 删除）。
 *
 * <p>⚠️ 变量是**明文**（列表含值）；写端点**刻意不要求** {@code confirmed}
 * （{@code 04} §一 的区分——明文值，非凭据）。
 */
@Tag(name = "CI/CD 变量", description = "流水线变量（明文，可回显）")
@RestController
@RequestMapping("/api/v1/ci/variables")
public class CiVariableController {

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
    public CiVariableController(
            SecretQueryService queryService,
            SecretCommandService commandService,
            CurrentOperatorResolver operatorResolver) {
        this.queryService = queryService;
        this.commandService = commandService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 变量列表（端点 18——**含值**）。
     *
     * @param pipelineId 作用域筛选（可空 = 不过滤）
     * @param page       页码（从 1 开始）
     * @param pageSize   每页条数
     * @return 分页结果
     */
    @GetMapping
    @RequiresPermission("ci:pipeline:view")
    @Operation(summary = "变量列表（含明文值）")
    public Result<PageResult<VariableResponse>> list(
            @RequestParam(required = false) Long pipelineId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        SecretQueryService.VariablePage slice =
                queryService.listVariables(TenantContext.requireId(), pipelineId, page, pageSize);
        return Result.success(PageResult.of(
                slice.records().stream().map(VariableResponse::from).toList(),
                slice.page(), slice.pageSize(), slice.total()));
    }

    /**
     * 新建 / 更新变量（端点 19——**upsert**：同键同作用域存在则更新值）。
     *
     * @param request 请求
     * @return 变量（含值）
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequiresPermission("ci:secret:manage")
    @Operation(summary = "新建 / 更新变量（同名同作用域覆盖旧值）")
    public Result<VariableResponse> save(@Valid @RequestBody SaveVariableRequest request) {
        return Result.success(VariableResponse.from(commandService.saveVariable(
                TenantContext.requireId(), request.toCommand(), operatorResolver.resolve(), Instant.now())));
    }

    /**
     * 删除变量（端点 20——硬删；无 428）。
     *
     * @param id 标识
     * @return 空成功
     */
    @DeleteMapping("/{id}")
    @RequiresPermission("ci:secret:manage")
    @Operation(summary = "删除变量")
    public Result<Void> delete(@PathVariable long id) {
        commandService.deleteVariable(TenantContext.requireId(), id, operatorResolver.resolve());
        return Result.success(null);
    }
}
