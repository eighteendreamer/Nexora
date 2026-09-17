package com.nexora.organization.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.organization.adapter.input.web.dto.CreateTeamRequest;
import com.nexora.organization.adapter.input.web.dto.DisableTeamRequest;
import com.nexora.organization.adapter.input.web.dto.TeamResponse;
import com.nexora.organization.adapter.input.web.dto.UpdateTeamRequest;
import com.nexora.organization.application.OrganizationCommandService;
import com.nexora.organization.application.OrganizationQueryService;
import com.nexora.organization.application.command.CreateTeamCommand;
import com.nexora.organization.application.command.DisableTeamCommand;
import com.nexora.organization.application.command.UpdateTeamCommand;
import com.nexora.organization.domain.model.Team;
import com.nexora.organization.domain.model.TeamStatus;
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
 * 团队接口。
 *
 * <p>对应 {@code 04-api-contract.md} 第 4 节。团队是扁平结构，不构成树。
 */
@Tag(name = "团队", description = "团队维护")
@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/teams")
public class TeamController {

    private final OrganizationCommandService commandService;
    private final OrganizationQueryService queryService;
    private final CurrentOperatorResolver operatorResolver;

    public TeamController(
            OrganizationCommandService commandService,
            OrganizationQueryService queryService,
            CurrentOperatorResolver operatorResolver) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 查询团队列表。
     *
     * @param organizationId 企业标识
     * @param status         状态筛选
     * @return 团队列表
     */
    @Operation(summary = "查询团队列表")
    @RequiresPermission("organization:team:view")
    @GetMapping
    public Result<List<TeamResponse>> list(
            @PathVariable long organizationId,
            @RequestParam(required = false) String status) {

        TeamStatus statusFilter = (status == null || status.isBlank())
                ? null
                : TeamStatus.valueOf(status);
        return Result.success(queryService
                .listTeams(TenantContext.requireId(), organizationId, statusFilter).stream()
                .map(TeamResponse::from)
                .toList());
    }

    /**
     * 查询团队详情。
     *
     * @param organizationId 企业标识
     * @param teamId         团队标识
     * @return 团队
     */
    @Operation(summary = "查询团队详情")
    @RequiresPermission("organization:team:view")
    @GetMapping("/{teamId}")
    public Result<TeamResponse> detail(
            @PathVariable long organizationId, @PathVariable long teamId) {
        return Result.success(TeamResponse.from(
                queryService.getTeam(TenantContext.requireId(), organizationId, teamId)));
    }

    /**
     * 创建团队。
     *
     * @param organizationId 企业标识
     * @param request        创建请求
     * @return 新建的团队
     */
    @Operation(summary = "创建团队")
    @RequiresPermission("organization:team:manage")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<TeamResponse> create(
            @PathVariable long organizationId, @Valid @RequestBody CreateTeamRequest request) {
        Team team = commandService.createTeam(
                TenantContext.requireId(),
                organizationId,
                new CreateTeamCommand(request.code(), request.name(), request.description()),
                operatorResolver.resolve());
        return Result.success(TeamResponse.from(team));
    }

    /**
     * 修改团队。
     *
     * @param organizationId 企业标识
     * @param teamId         团队标识
     * @param request        修改请求
     * @return 修改后的团队
     */
    @Operation(summary = "修改团队")
    @RequiresPermission("organization:team:manage")
    @PatchMapping("/{teamId}")
    public Result<TeamResponse> update(
            @PathVariable long organizationId,
            @PathVariable long teamId,
            @Valid @RequestBody UpdateTeamRequest request) {
        Team team = commandService.updateTeam(
                TenantContext.requireId(),
                organizationId,
                teamId,
                new UpdateTeamCommand(request.name(), request.description()),
                operatorResolver.resolve());
        return Result.success(TeamResponse.from(team));
    }

    /**
     * 停用团队。
     *
     * @param organizationId 企业标识
     * @param teamId         团队标识
     * @param request        停用请求
     * @return 停用后的团队
     */
    @Operation(summary = "停用团队")
    @RequiresPermission("organization:team:manage")
    @PostMapping("/{teamId}/disable")
    public Result<TeamResponse> disable(
            @PathVariable long organizationId,
            @PathVariable long teamId,
            @Valid @RequestBody DisableTeamRequest request) {
        Team team = commandService.disableTeam(
                TenantContext.requireId(),
                organizationId,
                teamId,
                new DisableTeamCommand(request.reason()),
                operatorResolver.resolve());
        return Result.success(TeamResponse.from(team));
    }
}
