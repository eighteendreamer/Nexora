package com.nexora.organization.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.organization.adapter.input.web.dto.AddEmployeeDepartmentRequest;
import com.nexora.organization.adapter.input.web.dto.AddEmployeeTeamRequest;
import com.nexora.organization.adapter.input.web.dto.EmployeeDepartmentResponse;
import com.nexora.organization.adapter.input.web.dto.EmployeeTeamResponse;
import com.nexora.organization.application.EmployeeAffiliationCommandService;
import com.nexora.organization.application.EmployeeQueryService;
import com.nexora.organization.application.command.AddEmployeeDepartmentCommand;
import com.nexora.organization.application.command.AddEmployeeTeamCommand;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 员工归属关系接口：员工-部门、员工-团队。
 *
 * <p>对应 {@code 04-api-contract.md} §6.5 与 §6.6。与
 * {@link EmployeeController} 共用企业前缀，但资源子路径不同，
 * 拆分理由见该类 Javadoc。
 *
 * <p>把某部门设为主部门时后端会自动清除该员工其它部门的主部门标记
 * （数据库有部分唯一索引兜底）。
 */
@Tag(name = "员工归属", description = "员工-部门与员工-团队关系")
@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/employees")
public class EmployeeAffiliationController {

    private final EmployeeAffiliationCommandService commandService;
    private final EmployeeQueryService queryService;
    private final CurrentOperatorResolver operatorResolver;

    public EmployeeAffiliationController(
            EmployeeAffiliationCommandService commandService,
            EmployeeQueryService queryService,
            CurrentOperatorResolver operatorResolver) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.operatorResolver = operatorResolver;
    }

    /**
     * 查询员工的部门归属，主部门排在首位。
     *
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @return 部门归属列表
     */
    @Operation(summary = "查询员工部门归属")
    @RequiresPermission("organization:employee:view")
    @GetMapping("/{employeeId}/departments")
    public Result<List<EmployeeDepartmentResponse>> listDepartments(
            @PathVariable long organizationId, @PathVariable long employeeId) {
        return Result.success(queryService
                .listEmployeeDepartments(TenantContext.requireId(), organizationId, employeeId)
                .stream()
                .map(EmployeeDepartmentResponse::from)
                .toList());
    }

    /**
     * 新增员工-部门归属。
     *
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param request        新增请求
     * @return 新建的关系
     */
    @Operation(summary = "新增员工部门归属")
    @RequiresPermission("organization:employee:manage")
    @PostMapping("/{employeeId}/departments")
    @ResponseStatus(HttpStatus.CREATED)
    public Result<EmployeeDepartmentResponse> addDepartment(
            @PathVariable long organizationId,
            @PathVariable long employeeId,
            @Valid @RequestBody AddEmployeeDepartmentRequest request) {
        long tenantId = TenantContext.requireId();
        commandService.addEmployeeDepartment(
                tenantId,
                organizationId,
                employeeId,
                new AddEmployeeDepartmentCommand(
                        request.departmentId(), request.isPrimary(), request.joinedAt()),
                operatorResolver.resolve());
        // 写后回读一次：只回写请求参数会让响应里的部门名称永远为空
        return Result.success(EmployeeDepartmentResponse.from(queryService.getEmployeeDepartment(
                tenantId, organizationId, employeeId, request.departmentId())));
    }

    /**
     * 把指定部门设为员工的主部门。
     *
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param departmentId   部门标识
     * @return 设为主部门的归属关系
     */
    @Operation(summary = "设置主部门")
    @RequiresPermission("organization:employee:manage")
    @PutMapping("/{employeeId}/departments/{departmentId}/primary")
    public Result<EmployeeDepartmentResponse> setPrimary(
            @PathVariable long organizationId,
            @PathVariable long employeeId,
            @PathVariable long departmentId) {
        long tenantId = TenantContext.requireId();
        commandService.setPrimaryDepartment(
                tenantId, organizationId, employeeId, departmentId, operatorResolver.resolve());
        return Result.success(EmployeeDepartmentResponse.from(queryService.getEmployeeDepartment(
                tenantId, organizationId, employeeId, departmentId)));
    }

    /**
     * 移除员工-部门归属。
     *
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param departmentId   部门标识
     * @return 空响应
     */
    @Operation(summary = "移除员工部门归属")
    @RequiresPermission("organization:employee:manage")
    @DeleteMapping("/{employeeId}/departments/{departmentId}")
    public Result<Void> removeDepartment(
            @PathVariable long organizationId,
            @PathVariable long employeeId,
            @PathVariable long departmentId) {
        commandService.removeEmployeeDepartment(
                TenantContext.requireId(),
                organizationId,
                employeeId,
                departmentId,
                operatorResolver.resolve());
        return Result.success();
    }

    /**
     * 查询员工的团队归属。
     *
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @return 团队归属列表
     */
    @Operation(summary = "查询员工团队归属")
    @RequiresPermission("organization:employee:view")
    @GetMapping("/{employeeId}/teams")
    public Result<List<EmployeeTeamResponse>> listTeams(
            @PathVariable long organizationId, @PathVariable long employeeId) {
        return Result.success(queryService
                .listEmployeeTeams(TenantContext.requireId(), organizationId, employeeId)
                .stream()
                .map(EmployeeTeamResponse::from)
                .toList());
    }

    /**
     * 新增员工-团队归属。
     *
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param request        新增请求
     * @return 新建的关系
     */
    @Operation(summary = "新增员工团队归属")
    @RequiresPermission("organization:employee:manage")
    @PostMapping("/{employeeId}/teams")
    @ResponseStatus(HttpStatus.CREATED)
    public Result<EmployeeTeamResponse> addTeam(
            @PathVariable long organizationId,
            @PathVariable long employeeId,
            @Valid @RequestBody AddEmployeeTeamRequest request) {
        long tenantId = TenantContext.requireId();
        commandService.addEmployeeTeam(
                tenantId,
                organizationId,
                employeeId,
                new AddEmployeeTeamCommand(
                        request.teamId(), request.teamRole(), request.joinedAt()),
                operatorResolver.resolve());
        // 写后回读一次：只回写请求参数会让响应里的团队名称永远为空
        return Result.success(EmployeeTeamResponse.from(queryService.getEmployeeTeam(
                tenantId, organizationId, employeeId, request.teamId())));
    }

    /**
     * 移除员工-团队归属。
     *
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param teamId         团队标识
     * @return 空响应
     */
    @Operation(summary = "移除员工团队归属")
    @RequiresPermission("organization:employee:manage")
    @DeleteMapping("/{employeeId}/teams/{teamId}")
    public Result<Void> removeTeam(
            @PathVariable long organizationId,
            @PathVariable long employeeId,
            @PathVariable long teamId) {
        commandService.removeEmployeeTeam(
                TenantContext.requireId(),
                organizationId,
                employeeId,
                teamId,
                operatorResolver.resolve());
        return Result.success();
    }
}
