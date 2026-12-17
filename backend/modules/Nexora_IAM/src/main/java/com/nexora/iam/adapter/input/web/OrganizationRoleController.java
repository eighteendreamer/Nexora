package com.nexora.iam.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.iam.adapter.input.web.dto.OrganizationRoleAssignmentResponse;
import com.nexora.iam.application.OrganizationRoleQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 企业角色分配视图。 */
@Tag(name = "IAM 角色分配")
@RestController
@RequestMapping("/api/v1/iam/organizations/{organizationId}/role-assignments")
public class OrganizationRoleController {

    private final OrganizationRoleQueryService queryService;

    public OrganizationRoleController(OrganizationRoleQueryService queryService) {
        this.queryService = queryService;
    }

    /** 查询当前租户指定企业的全部直接角色分配。 */
    @Operation(summary = "查询企业角色分配")
    @RequiresPermission("iam:user:view")
    @GetMapping
    public Result<List<OrganizationRoleAssignmentResponse>> list(@PathVariable long organizationId) {
        return Result.success(queryService.list(WebSupport.resolveTenantId(), organizationId).stream()
                .map(OrganizationRoleAssignmentResponse::from)
                .toList());
    }
}
