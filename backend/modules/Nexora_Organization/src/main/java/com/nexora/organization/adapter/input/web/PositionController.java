package com.nexora.organization.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.organization.adapter.input.web.dto.CreatePositionRequest;
import com.nexora.organization.adapter.input.web.dto.DisablePositionRequest;
import com.nexora.organization.adapter.input.web.dto.PositionResponse;
import com.nexora.organization.adapter.input.web.dto.UpdatePositionRequest;
import com.nexora.organization.application.OrganizationCommandService;
import com.nexora.organization.application.OrganizationQueryService;
import com.nexora.organization.application.command.CreatePositionCommand;
import com.nexora.organization.application.command.DisablePositionCommand;
import com.nexora.organization.application.command.UpdatePositionCommand;
import com.nexora.organization.domain.model.Position;
import com.nexora.organization.domain.model.PositionStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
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
 * 岗位接口。
 *
 * <p>对应 {@code 04-api-contract.md} 第 5 节。岗位是 HR 概念，
 * 与 M03 IAM 的权限角色是两回事，不建立强制映射。
 */
@Tag(name = "岗位", description = "岗位维护")
@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/positions")
public class PositionController {

    private final OrganizationCommandService commandService;
    private final OrganizationQueryService queryService;
    private final CurrentOperatorResolver operatorResolver;

    public PositionController(
            OrganizationCommandService commandService,
            OrganizationQueryService queryService,
            CurrentOperatorResolver operatorResolver) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 查询岗位列表。
     *
     * @param organizationId 企业标识
     * @param status         状态筛选
     * @return 岗位列表
     */
    @Operation(summary = "查询岗位列表")
    @RequiresPermission("organization:position:view")
    @GetMapping
    public Result<List<PositionResponse>> list(
            @PathVariable long organizationId,
            @RequestParam(required = false) String status) {

        PositionStatus statusFilter = (status == null || status.isBlank())
                ? null
                : PositionStatus.valueOf(status);
        return Result.success(queryService
                .listPositions(TenantContext.requireId(), organizationId, statusFilter).stream()
                .map(PositionResponse::from)
                .toList());
    }

    /**
     * 创建岗位。
     *
     * @param organizationId 企业标识
     * @param request        创建请求
     * @return 新建的岗位
     */
    @Operation(summary = "创建岗位")
    @RequiresPermission("organization:position:manage")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<PositionResponse> create(
            @PathVariable long organizationId,
            @Valid @RequestBody CreatePositionRequest request) {
        Position position = commandService.createPosition(
                TenantContext.requireId(),
                organizationId,
                new CreatePositionCommand(
                        request.code(), request.name(), request.level(), request.description()),
                operatorResolver.resolve());
        return Result.success(PositionResponse.from(position));
    }

    /**
     * 修改岗位。
     *
     * @param organizationId 企业标识
     * @param positionId     岗位标识
     * @param request        修改请求
     * @return 修改后的岗位
     */
    @Operation(summary = "修改岗位")
    @RequiresPermission("organization:position:manage")
    @PatchMapping("/{positionId}")
    public Result<PositionResponse> update(
            @PathVariable long organizationId,
            @PathVariable long positionId,
            @Valid @RequestBody UpdatePositionRequest request) {
        Position position = commandService.updatePosition(
                TenantContext.requireId(),
                organizationId,
                positionId,
                new UpdatePositionCommand(
                        request.name(), request.level(), request.description()),
                operatorResolver.resolve());
        return Result.success(PositionResponse.from(position));
    }

    /**
     * 停用岗位。
     *
     * @param organizationId 企业标识
     * @param positionId     岗位标识
     * @param request        停用请求
     * @return 停用后的岗位
     */
    @Operation(summary = "停用岗位")
    @RequiresPermission("organization:position:manage")
    @PostMapping("/{positionId}/disable")
    public Result<PositionResponse> disable(
            @PathVariable long organizationId,
            @PathVariable long positionId,
            @Valid @RequestBody DisablePositionRequest request) {
        Position position = commandService.disablePosition(
                TenantContext.requireId(),
                organizationId,
                positionId,
                new DisablePositionCommand(request.reason()),
                operatorResolver.resolve());
        return Result.success(PositionResponse.from(position));
    }
}
