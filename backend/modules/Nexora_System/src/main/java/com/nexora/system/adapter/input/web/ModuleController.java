package com.nexora.system.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.system.adapter.input.web.dto.DisableModuleRequest;
import com.nexora.system.adapter.input.web.dto.ModuleResponse;
import com.nexora.system.application.ModuleCommandService;
import com.nexora.system.application.ModuleQueryService;
import com.nexora.system.application.command.DisableModuleCommand;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 模块启停接口。
 *
 * <p>对应 {@code 04-api-contract.md} §3，权限见 §11。
 *
 * <p><strong>本接口只要求 {@code system:module:manage}，不要求被操作模块的权限</strong>
 * （决策 D28）：否则会陷入「要先有权限才能关掉权限模块」的死结。
 *
 * <p>模块是平台级运维数据，方法不接收也不传递租户标识。
 * 停用只写库并发事件，真正让「模块被禁用」生效的是 M00 刷新 {@code ModuleRegistry}
 * 与各模块自己的写守卫——本控制器不替别人拦请求。
 */
@Tag(name = "系统模块", description = "模块注册列表与启停")
@RestController
@RequestMapping("/api/v1/system/modules")
public class ModuleController {

    private final ModuleCommandService commandService;
    private final ModuleQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param commandService 模块写用例
     * @param queryService   模块读用例
     */
    public ModuleController(ModuleCommandService commandService, ModuleQueryService queryService) {
        this.commandService = commandService;
        this.queryService = queryService;
    }

    /**
     * 查询模块列表。
     *
     * @return 模块注册信息列表
     */
    @Operation(summary = "查询模块列表")
    @RequiresPermission("system:module:view")
    @GetMapping
    public Result<List<ModuleResponse>> list() {
        return Result.success(
                queryService.listModules().stream().map(ModuleResponse::from).toList());
    }

    /**
     * 启用模块。
     *
     * <p>不需要二次确认：它是恢复性操作，最坏结果是某个模块又可以被访问。
     *
     * @param moduleName 模块短名
     * @return 启用后的注册信息
     */
    @Operation(summary = "启用模块")
    @RequiresPermission("system:module:manage")
    @PostMapping("/{moduleName}/enable")
    public Result<ModuleResponse> enable(@PathVariable String moduleName) {
        return Result.success(ModuleResponse.from(commandService.enableModule(moduleName)));
    }

    /**
     * 停用模块（高危，需二次确认）。
     *
     * <p>核心模块（{@code core}）由用例拒绝（{@code SYS_MODULE_CORE_IMMUTABLE}）：
     * 它是所有模块的基础，停掉它等于整个系统不可用。
     *
     * @param moduleName 模块短名
     * @param request    停用请求
     * @return 停用后的注册信息
     */
    @Operation(summary = "停用模块")
    @RequiresPermission("system:module:manage")
    @PostMapping("/{moduleName}/disable")
    public Result<ModuleResponse> disable(
            @PathVariable String moduleName, @Valid @RequestBody DisableModuleRequest request) {
        return Result.success(
                ModuleResponse.from(
                        commandService.disableModule(
                                moduleName,
                                new DisableModuleCommand(request.reason(), request.confirmed()))));
    }
}
