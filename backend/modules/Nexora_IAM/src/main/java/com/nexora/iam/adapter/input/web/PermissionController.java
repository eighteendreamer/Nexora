package com.nexora.iam.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.iam.adapter.input.web.dto.MenuNodeResponse;
import com.nexora.iam.adapter.input.web.dto.PermissionResponse;
import com.nexora.iam.application.RoleQueryService;
import com.nexora.iam.application.query.MenuTreeNode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 权限点与菜单接口（**只读**）。
 *
 * <p>对应 {@code 04-api-contract.md} §5。权限点是**代码契约的一部分**，
 * 由各业务模块声明、随发布更新，因此刻意不提供写接口（决策 D28）。
 */
@Tag(name = "IAM 权限点", description = "权限点注册表与菜单树（只读）")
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

    /**
     * 查询菜单树。
     *
     * @return 嵌套菜单结构
     */
    @Operation(summary = "查询菜单树")
    @RequiresPermission("iam:role:view")
    @GetMapping("/menus/tree")
    public Result<List<MenuNodeResponse>> menuTree() {
        return Result.success(
                queryService.menuTree().stream().map(PermissionController::toMenuNode).toList());
    }

    private static MenuNodeResponse toMenuNode(MenuTreeNode node) {
        return new MenuNodeResponse(
                node.code(),
                node.name(),
                node.path(),
                node.children().stream().map(PermissionController::toMenuNode).toList());
    }
}
