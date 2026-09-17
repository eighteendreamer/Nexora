package com.nexora.organization.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.organization.adapter.input.web.dto.CreateDepartmentRequest;
import com.nexora.organization.adapter.input.web.dto.DepartmentResponse;
import com.nexora.organization.adapter.input.web.dto.DepartmentTreeResponse;
import com.nexora.organization.adapter.input.web.dto.DisableDepartmentRequest;
import com.nexora.organization.adapter.input.web.dto.MoveDepartmentRequest;
import com.nexora.organization.adapter.input.web.dto.UpdateDepartmentRequest;
import com.nexora.organization.application.DepartmentCommandService;
import com.nexora.organization.application.OrganizationQueryService;
import com.nexora.organization.application.command.CreateDepartmentCommand;
import com.nexora.organization.application.command.DisableDepartmentCommand;
import com.nexora.organization.application.command.MoveDepartmentCommand;
import com.nexora.organization.application.command.UpdateDepartmentCommand;
import com.nexora.organization.domain.model.Department;
import com.nexora.organization.domain.model.DepartmentStatus;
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
 * 部门接口。
 *
 * <p>对应 {@code 04-api-contract.md} 第 3 节。企业标识进 URL，
 * 使双层隔离在接口上可见（决策 D23）。
 */
@Tag(name = "部门", description = "部门树与部门维护")
@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/departments")
public class DepartmentController {

    private final DepartmentCommandService commandService;
    private final OrganizationQueryService queryService;
    private final CurrentOperatorResolver operatorResolver;

    public DepartmentController(
            DepartmentCommandService commandService,
            OrganizationQueryService queryService,
            CurrentOperatorResolver operatorResolver) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 查询部门树（嵌套结构，由后端组装）。
     *
     * @param organizationId 企业标识
     * @return 根节点列表
     */
    @Operation(summary = "查询部门树")
    @RequiresPermission("organization:department:view")
    @GetMapping("/tree")
    public Result<List<DepartmentTreeResponse>> tree(@PathVariable long organizationId) {
        return Result.success(queryService
                .getDepartmentTree(TenantContext.requireId(), organizationId).stream()
                .map(DepartmentTreeResponse::from)
                .toList());
    }

    /**
     * 查询部门列表（扁平）。
     *
     * @param organizationId 企业标识
     * @param status         状态筛选
     * @return 部门列表
     */
    @Operation(summary = "查询部门列表")
    @RequiresPermission("organization:department:view")
    @GetMapping
    public Result<List<DepartmentResponse>> list(
            @PathVariable long organizationId,
            @RequestParam(required = false) String status) {

        DepartmentStatus statusFilter = (status == null || status.isBlank())
                ? null
                : DepartmentStatus.valueOf(status);
        return Result.success(queryService
                .listDepartments(TenantContext.requireId(), organizationId, statusFilter).stream()
                .map(DepartmentResponse::from)
                .toList());
    }

    /**
     * 创建部门。{@code parentId} 为空表示创建根部门。
     *
     * @param organizationId 企业标识
     * @param request        创建请求
     * @return 新建的部门
     */
    @Operation(summary = "创建部门")
    @RequiresPermission("organization:department:manage")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<DepartmentResponse> create(
            @PathVariable long organizationId,
            @Valid @RequestBody CreateDepartmentRequest request) {
        Department department = commandService.createDepartment(
                TenantContext.requireId(),
                organizationId,
                new CreateDepartmentCommand(
                        request.parentId(),
                        request.code(),
                        request.name(),
                        request.leaderEmployeeId(),
                        request.sortOrder()),
                operatorResolver.resolve());
        return Result.success(DepartmentResponse.from(department));
    }

    /**
     * 修改部门。
     *
     * @param organizationId 企业标识
     * @param departmentId   部门标识
     * @param request        修改请求
     * @return 修改后的部门
     */
    @Operation(summary = "修改部门")
    @RequiresPermission("organization:department:manage")
    @PatchMapping("/{departmentId}")
    public Result<DepartmentResponse> update(
            @PathVariable long organizationId,
            @PathVariable long departmentId,
            @Valid @RequestBody UpdateDepartmentRequest request) {
        Department department = commandService.updateDepartment(
                TenantContext.requireId(),
                organizationId,
                departmentId,
                new UpdateDepartmentCommand(
                        request.name(), request.leaderEmployeeId(), request.sortOrder()),
                operatorResolver.resolve());
        return Result.success(DepartmentResponse.from(department));
    }

    /**
     * 移动部门（高危）。整棵子树的路径与层级会在同一事务内重建。
     *
     * @param organizationId 企业标识
     * @param departmentId   部门标识
     * @param request        移动请求，{@code confirmed} 必须为 {@code true}
     * @return 移动后的部门
     */
    @Operation(summary = "移动部门")
    @RequiresPermission("organization:department:manage")
    @PostMapping("/{departmentId}/move")
    public Result<DepartmentResponse> move(
            @PathVariable long organizationId,
            @PathVariable long departmentId,
            @Valid @RequestBody MoveDepartmentRequest request) {
        Department department = commandService.moveDepartment(
                TenantContext.requireId(),
                organizationId,
                departmentId,
                new MoveDepartmentCommand(
                        request.newParentId(), request.reason(), request.confirmed()),
                operatorResolver.resolve());
        return Result.success(DepartmentResponse.from(department));
    }

    /**
     * 停用部门（高危）。存在下级或仍有在职员工时拒绝，不自动级联。
     *
     * @param organizationId 企业标识
     * @param departmentId   部门标识
     * @param request        停用请求，{@code confirmed} 必须为 {@code true}
     * @return 停用后的部门
     */
    @Operation(summary = "停用部门")
    @RequiresPermission("organization:department:manage")
    @PostMapping("/{departmentId}/disable")
    public Result<DepartmentResponse> disable(
            @PathVariable long organizationId,
            @PathVariable long departmentId,
            @Valid @RequestBody DisableDepartmentRequest request) {
        Department department = commandService.disableDepartment(
                TenantContext.requireId(),
                organizationId,
                departmentId,
                new DisableDepartmentCommand(request.reason(), request.confirmed()),
                operatorResolver.resolve());
        return Result.success(DepartmentResponse.from(department));
    }
}
