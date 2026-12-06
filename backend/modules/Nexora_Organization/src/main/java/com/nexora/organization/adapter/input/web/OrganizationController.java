package com.nexora.organization.adapter.input.web;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.organization.adapter.input.web.dto.ChangeOrganizationStatusRequest;
import com.nexora.organization.adapter.input.web.dto.CreateOrganizationRequest;
import com.nexora.organization.adapter.input.web.dto.OrganizationDetailResponse;
import com.nexora.organization.adapter.input.web.dto.OrganizationResponse;
import com.nexora.organization.adapter.input.web.dto.UpdateOrganizationRequest;
import com.nexora.organization.application.OrganizationCommandService;
import com.nexora.organization.application.OrganizationQueryService;
import com.nexora.organization.application.command.ChangeOrganizationStatusCommand;
import com.nexora.organization.application.command.CreateOrganizationCommand;
import com.nexora.organization.application.command.UpdateOrganizationCommand;
import com.nexora.organization.domain.model.Organization;
import com.nexora.organization.domain.model.OrganizationStatus;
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
 * 企业生命周期接口。
 *
 * <p>对应 {@code 04-api-contract.md} 第 2 节，权限点见
 * {@code 05-permission-matrix.md}。
 *
 * <p>租户标识一律取自 {@link TenantContext}（由登录后的租户切换写入），
 * 不从 URL 或请求体读取——那等于让调用方自报租户。
 * 企业标识则显式进 URL，使双层隔离在接口上可见（决策 D23）。
 */
@Tag(name = "企业", description = "企业生命周期")
@RestController
@RequestMapping("/api/v1/organizations")
public class OrganizationController {

    private final OrganizationCommandService commandService;
    private final OrganizationQueryService queryService;
    private final CurrentOperatorResolver operatorResolver;

    public OrganizationController(
            OrganizationCommandService commandService,
            OrganizationQueryService queryService,
            CurrentOperatorResolver operatorResolver) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 创建企业。编码已存在且未停用时返回既有企业（幂等）。
     *
     * @param request 创建请求
     * @return 新建或既有的企业
     */
    @Operation(summary = "创建企业")
    @RequiresPermission("organization:create")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<OrganizationResponse> create(@Valid @RequestBody CreateOrganizationRequest request) {
        Organization organization = commandService.createOrganization(
                TenantContext.requireId(),
                new CreateOrganizationCommand(
                        request.code(),
                        request.name(),
                        request.shortName(),
                        request.industry(),
                        request.scale(),
                        request.legalName(),
                        request.creditCode(),
                        request.website(),
                        request.address(),
                        request.contactName()),
                operatorResolver.resolve());
        return Result.success(OrganizationResponse.from(organization));
    }

    /**
     * 分页查询企业。
     *
     * @param status   状态筛选
     * @param keyword  关键字，匹配编码或名称
     * @param page     页码，从 1 开始
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @Operation(summary = "分页查询企业")
    @RequiresPermission("organization:view")
    @GetMapping
    public Result<PageResult<OrganizationResponse>> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {

        OrganizationStatus statusFilter = (status == null || status.isBlank())
                ? null
                : OrganizationStatus.valueOf(status);
        PageSlice<Organization> slice = queryService.pageOrganizations(
                TenantContext.requireId(), statusFilter, keyword, page, pageSize);

        List<OrganizationResponse> records =
                slice.items().stream().map(OrganizationResponse::from).toList();
        return Result.success(
                PageResult.of(records, slice.pageNumber(), slice.pageSize(), slice.total()));
    }

    /**
     * 查询企业详情，附带部门数、团队数、岗位数、在职员工数。
     *
     * @param id 企业标识
     * @return 企业详情
     */
    @Operation(summary = "查询企业详情")
    @RequiresPermission("organization:view")
    @GetMapping("/{id}")
    public Result<OrganizationDetailResponse> detail(@PathVariable long id) {
        return Result.success(OrganizationDetailResponse.from(
                queryService.getOrganizationDetail(TenantContext.requireId(), id)));
    }

    /**
     * 修改企业。
     *
     * @param id      企业标识
     * @param request 修改请求
     * @return 修改后的企业
     */
    @Operation(summary = "修改企业")
    @RequiresPermission("organization:update")
    @PatchMapping("/{id}")
    public Result<OrganizationResponse> update(
            @PathVariable long id, @Valid @RequestBody UpdateOrganizationRequest request) {
        Organization organization = commandService.updateOrganization(
                TenantContext.requireId(),
                id,
                new UpdateOrganizationCommand(
                        request.name(),
                        request.shortName(),
                        request.logoUrl(),
                        request.industry(),
                        request.scale(),
                        request.legalName(),
                        request.creditCode(),
                        request.website(),
                        request.address(),
                        request.contactName()),
                operatorResolver.resolve());
        return Result.success(OrganizationResponse.from(organization));
    }

    /**
     * 停用企业（高危）。
     *
     * @param id      企业标识
     * @param request 状态变更请求，{@code confirmed} 必须为 {@code true}
     * @return 变更后的企业
     */
    @Operation(summary = "停用企业")
    @RequiresPermission("organization:disable")
    @PostMapping("/{id}/disable")
    public Result<OrganizationResponse> disable(
            @PathVariable long id, @Valid @RequestBody ChangeOrganizationStatusRequest request) {
        return Result.success(OrganizationResponse.from(changeStatus(
                id, ChangeOrganizationStatusCommand.OrganizationStatusAction.DISABLE, request)));
    }

    /**
     * 启用企业（高危）。
     *
     * @param id      企业标识
     * @param request 状态变更请求，{@code confirmed} 必须为 {@code true}
     * @return 变更后的企业
     */
    @Operation(summary = "启用企业")
    @RequiresPermission("organization:disable")
    @PostMapping("/{id}/enable")
    public Result<OrganizationResponse> enable(
            @PathVariable long id, @Valid @RequestBody ChangeOrganizationStatusRequest request) {
        return Result.success(OrganizationResponse.from(changeStatus(
                id, ChangeOrganizationStatusCommand.OrganizationStatusAction.ENABLE, request)));
    }

    private Organization changeStatus(
            long id,
            ChangeOrganizationStatusCommand.OrganizationStatusAction action,
            ChangeOrganizationStatusRequest request) {
        return commandService.changeOrganizationStatus(
                TenantContext.requireId(),
                id,
                new ChangeOrganizationStatusCommand(
                        action, request.reason(), request.confirmed()),
                operatorResolver.resolve());
    }
}
