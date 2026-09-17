package com.nexora.iam.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.iam.adapter.input.web.dto.PermissionResponse;
import com.nexora.iam.application.RoleQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 权限点接口（**只读**）。
 *
 * <p>对应 {@code 04-api-contract.md} §5。权限点是**代码契约的一部分**，
 * 由各业务模块声明、随发布更新，因此刻意不提供写接口（决策 D28）。
 *
 * <p><strong>菜单树不在本模块</strong>（决策 D1）：菜单是平台元数据，
 * 权威来源是 M04，接口为 {@code GET /api/v1/system/menus/tree}。
 * 本模块只保留「谁能看见」——见 {@code /auth/me} 的可见菜单与
 * {@code PUT /roles/{id}/menus} 的角色配置。
 */
@Tag(name = "IAM 权限点", description = "权限点注册表（只读）")
@RestController
@RequestMapping("/api/v1/iam")
public class PermissionController {

    private final RoleQueryService queryService;

    public PermissionController(RoleQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 查询权限点。
     *
     * @param resource 资源筛选，为空表示全部
     * @return 权限点列表
     */
    @Operation(summary = "查询权限点")
    @RequiresPermission("iam:role:view")
    @GetMapping("/permissions")
    public Result<List<PermissionResponse>> listPermissions(
            @RequestParam(required = false) String resource) {
        return Result.success(
                queryService.listPermissions(resource).stream()
                        .map(PermissionResponse::from)
                        .toList());
    }

}
