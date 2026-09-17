package com.nexora.system.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.system.adapter.input.web.dto.CreateMenuRequest;
import com.nexora.system.adapter.input.web.dto.MenuResponse;
import com.nexora.system.adapter.input.web.dto.MenuTreeResponse;
import com.nexora.system.adapter.input.web.dto.UpdateMenuRequest;
import com.nexora.system.application.MenuCommandService;
import com.nexora.system.application.MenuQueryService;
import com.nexora.system.application.command.CreateMenuCommand;
import com.nexora.system.application.command.DeleteMenuCommand;
import com.nexora.system.application.command.UpdateMenuCommand;
import com.nexora.system.domain.model.Menu;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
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
 * 菜单接口。
 *
 * <p>对应 {@code 04-api-contract.md} §2，权限见 §11。
 *
 * <p><strong>菜单是平台级元数据</strong>（{@code 01-module-design.md} §4）：
 * 所有租户共用一份目录，因此本控制器的方法<strong>不接收也不传递租户标识</strong>，
 * 也不存在「租户自己那份菜单」。
 *
 * <p><strong>不提供改码接口</strong>（决策 D29）：{@code code} 是 M03
 * {@code iam_role_menu} 的关联键，改码会静默打断已有角色配置——某个角色会凭空
 * 少一个菜单，而改的人完全不知道。要改只能删了重建。
 */
@Tag(name = "系统菜单", description = "菜单目录的扁平列表、树、增删改")
@RestController
@RequestMapping("/api/v1/system/menus")
public class MenuController {

    private final MenuCommandService commandService;
    private final MenuQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param commandService 菜单写用例
     * @param queryService   菜单读用例
     */
    public MenuController(MenuCommandService commandService, MenuQueryService queryService) {
        this.commandService = commandService;
        this.queryService = queryService;
    }

    /**
     * 查询菜单扁平列表。
     *
     * @return 菜单列表
     */
    @Operation(summary = "查询菜单扁平列表")
    @RequiresPermission("system:menu:view")
    @GetMapping
    public Result<List<MenuResponse>> list() {
        return Result.success(
                queryService.listMenus().stream().map(MenuResponse::from).toList());
    }

    /**
     * 查询菜单树。
     *
     * @return 嵌套菜单结构
     */
    @Operation(summary = "查询菜单树")
    @RequiresPermission("system:menu:view")
    @GetMapping("/tree")
    public Result<List<MenuTreeResponse>> tree() {
        return Result.success(
                queryService.menuTree().stream().map(MenuTreeResponse::from).toList());
    }

    /**
     * 创建菜单。
     *
     * @param request 创建请求
     * @return 新建菜单
     */
    @Operation(summary = "创建菜单")
    @RequiresPermission("system:menu:manage")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Result<MenuResponse> create(@Valid @RequestBody CreateMenuRequest request) {
        Menu menu =
                commandService.createMenu(
                        new CreateMenuCommand(
                                request.parentId(),
                                request.code(),
                                request.name(),
                                request.type(),
                                request.path(),
                                request.icon(),
                                request.i18nKey(),
                                request.permissionCode(),
                                request.sortOrder(),
                                request.visible()));
        return Result.success(MenuResponse.from(menu));
    }

    /**
     * 修改菜单（部分更新）。
     *
     * @param menuId  菜单标识
     * @param request 修改请求
     * @return 修改后的菜单
     */
    @Operation(summary = "修改菜单")
    @RequiresPermission("system:menu:manage")
    @PatchMapping("/{menuId}")
    public Result<MenuResponse> update(
            @PathVariable long menuId, @Valid @RequestBody UpdateMenuRequest request) {
        Menu menu =
                commandService.updateMenu(
                        menuId,
                        new UpdateMenuCommand(
                                request.name(),
                                request.path(),
                                request.icon(),
                                request.i18nKey(),
                                request.permissionCode(),
                                request.sortOrder(),
                                request.visible()));
        return Result.success(MenuResponse.from(menu));
    }

    /**
     * 删除菜单（高危，需二次确认）。
     *
     * <p>有下级时由用例拒绝（{@code SYS_MENU_IN_USE}），不做级联删除：
     * 级联会让管理员在不知情的情况下丢掉整棵子树。
     *
     * @param menuId    菜单标识
     * @param confirmed 是否已二次确认
     * @return 空响应
     */
    @Operation(summary = "删除菜单")
    @RequiresPermission("system:menu:manage")
    @DeleteMapping("/{menuId}")
    public Result<Void> delete(
            @PathVariable long menuId,
            @RequestParam(defaultValue = "false") boolean confirmed) {
        commandService.deleteMenu(menuId, new DeleteMenuCommand(confirmed));
        return Result.success(null);
    }
}
