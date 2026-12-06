package com.nexora.organization.adapter.input.web;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.core.common.response.PageResult;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.organization.adapter.input.web.dto.CreateEmployeeRequest;
import com.nexora.organization.adapter.input.web.dto.DisableEmployeeRequest;
import com.nexora.organization.adapter.input.web.dto.EmployeeDetailResponse;
import com.nexora.organization.adapter.input.web.dto.EmployeeResponse;
import com.nexora.organization.adapter.input.web.dto.OnboardEmployeeRequest;
import com.nexora.organization.adapter.input.web.dto.ResignEmployeeRequest;
import com.nexora.organization.adapter.input.web.dto.UpdateEmployeeRequest;
import com.nexora.organization.application.EmployeeCommandService;
import com.nexora.organization.application.EmployeeQueryService;
import com.nexora.organization.application.command.CreateEmployeeCommand;
import com.nexora.organization.application.command.DisableEmployeeCommand;
import com.nexora.organization.application.command.OnboardEmployeeCommand;
import com.nexora.organization.application.command.ResignEmployeeCommand;
import com.nexora.organization.application.command.UpdateEmployeeCommand;
import com.nexora.organization.domain.model.Employee;
import com.nexora.organization.domain.model.EmployeeStatus;
import com.nexora.organization.domain.repository.EmployeeQuery;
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
 * 员工档案接口。
 *
 * <p>对应 {@code 04-api-contract.md} 第 6 节中「档案与状态」部分。
 * 归属关系（部门 / 团队）的接口拆在 {@link EmployeeAffiliationController}：
 * 实施文档 §51 要求单个 Controller 不超过 300 行，而本节接口共 15 个，
 * 拆分依据是「档案自身」与「关系子资源」两类不同的资源。
 */
@Tag(name = "员工", description = "员工档案与状态")
@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/employees")
public class EmployeeController {

    private final EmployeeCommandService commandService;
    private final EmployeeQueryService queryService;
    private final CurrentOperatorResolver operatorResolver;

    public EmployeeController(
            EmployeeCommandService commandService,
            EmployeeQueryService queryService,
            CurrentOperatorResolver operatorResolver) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 分页查询员工。
     *
     * @param organizationId 企业标识
     * @param status         状态筛选
     * @param departmentId   部门筛选，命中该部门下的员工
     * @param teamId         团队筛选
     * @param keyword        关键字，匹配工号或姓名
     * @param page           页码，从 1 开始
     * @param pageSize       每页条数
     * @return 分页结果
     */
    @Operation(summary = "分页查询员工")
    @RequiresPermission("organization:employee:view")
    @GetMapping
    @SuppressWarnings("checkstyle:ParameterNumber")
    public Result<PageResult<EmployeeResponse>> list(
            @PathVariable long organizationId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) Long teamId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {

        EmployeeStatus statusFilter = (status == null || status.isBlank())
                ? null
                : EmployeeStatus.valueOf(status);
        EmployeeQuery query = new EmployeeQuery(statusFilter, departmentId, teamId, keyword);
        PageSlice<Employee> slice = queryService.pageEmployees(
                TenantContext.requireId(), organizationId, query, page, pageSize);

        List<EmployeeResponse> records =
                slice.items().stream().map(EmployeeResponse::from).toList();
        return Result.success(
                PageResult.of(records, slice.pageNumber(), slice.pageSize(), slice.total()));
    }

    /**
     * 查询员工详情，含所属部门、团队与岗位名称。
     *
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @return 员工详情
     */
    @Operation(summary = "查询员工详情")
    @RequiresPermission("organization:employee:view")
    @GetMapping("/{employeeId}")
    public Result<EmployeeDetailResponse> detail(
            @PathVariable long organizationId, @PathVariable long employeeId) {
        return Result.success(EmployeeDetailResponse.from(queryService.getEmployeeDetail(
                TenantContext.requireId(), organizationId, employeeId)));
    }

    /**
     * 创建员工档案，初始状态为 {@code PENDING}（待入职）。
     *
     * @param organizationId 企业标识
     * @param request        创建请求
     * @return 新建的员工
     */
    @Operation(summary = "创建员工档案")
    @RequiresPermission("organization:employee:manage")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<EmployeeResponse> create(
            @PathVariable long organizationId, @Valid @RequestBody CreateEmployeeRequest request) {
        Employee employee = commandService.createEmployee(
                TenantContext.requireId(),
                organizationId,
                new CreateEmployeeCommand(
                        request.employeeNo(),
                        request.name(),
                        request.email(),
                        request.phone(),
                        request.positionId(),
                        request.employmentType(),
                        request.workLocation(),
                        request.managerEmployeeId()),
                operatorResolver.resolve());
        return Result.success(EmployeeResponse.from(employee));
    }

    /**
     * 修改员工档案。
     *
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param request        修改请求
     * @return 修改后的员工
     */
    @Operation(summary = "修改员工档案")
    @RequiresPermission("organization:employee:manage")
    @PatchMapping("/{employeeId}")
    public Result<EmployeeResponse> update(
            @PathVariable long organizationId,
            @PathVariable long employeeId,
            @Valid @RequestBody UpdateEmployeeRequest request) {
        Employee employee = commandService.updateEmployee(
                TenantContext.requireId(),
                organizationId,
                employeeId,
                new UpdateEmployeeCommand(
                        request.name(), request.email(), request.phone(), request.positionId(),
                        request.employmentType(), request.workLocation(),
                        request.managerEmployeeId(), request.clearManager(),
                        request.userId(), request.clearUser()),
                operatorResolver.resolve());
        return Result.success(EmployeeResponse.from(employee));
    }

    /**
     * 办理入职。
     *
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param request        入职请求
     * @return 入职后的员工
     */
    @Operation(summary = "办理入职")
    @RequiresPermission("organization:employee:manage")
    @PostMapping("/{employeeId}/onboard")
    public Result<EmployeeResponse> onboard(
            @PathVariable long organizationId,
            @PathVariable long employeeId,
            @Valid @RequestBody OnboardEmployeeRequest request) {
        Employee employee = commandService.onboardEmployee(
                TenantContext.requireId(),
                organizationId,
                employeeId,
                new OnboardEmployeeCommand(request.hiredAt()),
                operatorResolver.resolve());
        return Result.success(EmployeeResponse.from(employee));
    }

    /**
     * 办理离职（高危）。离职为终态，日期与原因均必填。
     *
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param request        离职请求，{@code confirmed} 必须为 {@code true}
     * @return 离职后的员工
     */
    @Operation(summary = "办理离职")
    @RequiresPermission("organization:employee:offboard")
    @PostMapping("/{employeeId}/resign")
    public Result<EmployeeResponse> resign(
            @PathVariable long organizationId,
            @PathVariable long employeeId,
            @Valid @RequestBody ResignEmployeeRequest request) {
        Employee employee = commandService.resignEmployee(
                TenantContext.requireId(),
                organizationId,
                employeeId,
                new ResignEmployeeCommand(
                        request.resignedAt(), request.reason(), request.confirmed()),
                operatorResolver.resolve());
        return Result.success(EmployeeResponse.from(employee));
    }

    /**
     * 禁用员工。
     *
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param request        禁用请求
     * @return 禁用后的员工
     */
    @Operation(summary = "禁用员工")
    @RequiresPermission("organization:employee:manage")
    @PostMapping("/{employeeId}/disable")
    public Result<EmployeeResponse> disable(
            @PathVariable long organizationId,
            @PathVariable long employeeId,
            @Valid @RequestBody DisableEmployeeRequest request) {
        Employee employee = commandService.disableEmployee(
                TenantContext.requireId(),
                organizationId,
                employeeId,
                new DisableEmployeeCommand(request.reason()),
                operatorResolver.resolve());
        return Result.success(EmployeeResponse.from(employee));
    }

    /**
     * 启用员工。
     *
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @return 启用后的员工
     */
    @Operation(summary = "启用员工")
    @RequiresPermission("organization:employee:manage")
    @PostMapping("/{employeeId}/enable")
    public Result<EmployeeResponse> enable(
            @PathVariable long organizationId, @PathVariable long employeeId) {
        Employee employee = commandService.enableEmployee(
                TenantContext.requireId(), organizationId, employeeId, operatorResolver.resolve());
        return Result.success(EmployeeResponse.from(employee));
    }
}
