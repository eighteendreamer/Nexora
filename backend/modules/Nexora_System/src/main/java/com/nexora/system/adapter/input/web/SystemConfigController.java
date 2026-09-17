package com.nexora.system.adapter.input.web;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.system.adapter.input.web.dto.SetSystemConfigRequest;
import com.nexora.system.adapter.input.web.dto.SystemConfigResponse;
import com.nexora.system.application.SystemConfigCommandService;
import com.nexora.system.application.SystemConfigQueryService;
import com.nexora.system.application.command.SetSystemConfigCommand;
import com.nexora.system.application.query.SystemConfigView;
import com.nexora.system.domain.SystemErrorCode;
import com.nexora.system.domain.model.ConfigKey;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统参数接口。
 *
 * <p>对应 {@code 04-api-contract.md} §4，权限见 §11。
 *
 * <p><strong>租户标识一律取自 {@link TenantContext}，不接受请求参数自报</strong>：
 * 契约 §4.1 的示例里带了 {@code tenantId} 查询参数，但那是「平台管理员查看某个租户」
 * 的场景；把它做成可自由传入的参数，等于任何持有 {@code system:config:view} 的
 * 租户管理员都能读取别的租户的配置（跨租户越权）。平台默认（{@code tenantId = 0}）
 * 由平台管理员自身的上下文天然命中，不需要额外参数。
 * <strong>此点与契约 §4.1 示例存在偏差，需评审确认</strong>：若确需跨租户查看，
 * 应另开一个受平台级权限保护、且带审计的接口，而不是放宽本接口。
 *
 * <p>响应一律带 {@code origin} 与 {@code platformValue}：没有它们，管理员改完配置
 * 无法判断哪些是覆盖、哪些是继承，也就无法安全地「恢复默认」（决策 D24）。
 */
@Tag(name = "系统参数", description = "两级配置的查询、设置与恢复默认")
@RestController
@RequestMapping("/api/v1/system/configs")
public class SystemConfigController {

    private final SystemConfigCommandService commandService;
    private final SystemConfigQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param commandService 系统参数写用例
     * @param queryService   系统参数读用例
     */
    public SystemConfigController(
            SystemConfigCommandService commandService, SystemConfigQueryService queryService) {
        this.commandService = commandService;
        this.queryService = queryService;
    }

    /**
     * 查询当前租户可见的配置列表（含继承而来的平台默认项）。
     *
     * @param prefix 键前缀过滤（如 {@code storage.}），可为 {@code null}
     * @return 配置列表，敏感项的值已掩码
     */
    @Operation(summary = "查询系统参数列表")
    @RequiresPermission("system:config:view")
    @GetMapping
    public Result<List<SystemConfigResponse>> list(
            @RequestParam(required = false) String prefix) {
        return Result.success(
                queryService.listConfigs(TenantContext.requireId(), prefix).stream()
                        .map(SystemConfigResponse::from)
                        .toList());
    }

    /**
     * 设置系统参数（含租户覆盖）。
     *
     * <p>返回设置后的完整读模型而不是写入值：敏感项写入的是 {@code vault://} 引用，
     * 直接把写入值回显出去会绕开「读取一律掩码」的约定；同时管理界面也需要立刻拿到
     * 最新的 {@code origin} 与 {@code platformValue} 才能正确渲染。
     *
     * @param key     配置键
     * @param request 设置请求
     * @return 设置后的配置读模型
     */
    @Operation(summary = "设置系统参数")
    @RequiresPermission("system:config:manage")
    @PutMapping("/{key}")
    public Result<SystemConfigResponse> set(
            @PathVariable String key, @Valid @RequestBody SetSystemConfigRequest request) {
        long tenantId = TenantContext.requireId();
        String configKey = ConfigKey.of(key).value();
        commandService.setConfig(
                tenantId,
                new SetSystemConfigCommand(
                        configKey, request.value(), request.valueType(), request.description()));
        return Result.success(SystemConfigResponse.from(requireView(tenantId, configKey)));
    }

    /**
     * 删除租户覆盖，回落到平台默认。
     *
     * <p><strong>恢复默认是删除租户级记录，而不是把平台值写回租户级</strong>：
     * 写回会把「继承」变成「覆盖」，之后就再也回不到继承态。
     *
     * @param key 配置键
     * @return 空响应
     */
    @Operation(summary = "删除租户覆盖（恢复平台默认）")
    @RequiresPermission("system:config:manage")
    @DeleteMapping("/{key}")
    public Result<Void> delete(@PathVariable String key) {
        commandService.deleteConfig(TenantContext.requireId(), ConfigKey.of(key).value());
        return Result.success(null);
    }

    /** 回查刚写入的配置，取其带来源标记的读模型。 */
    private SystemConfigView requireView(long tenantId, String configKey) {
        return queryService.listConfigs(tenantId, configKey).stream()
                .filter(view -> configKey.equals(view.key()))
                .findFirst()
                .orElseThrow(() -> new NexoraException(
                        SystemErrorCode.CONFIG_NOT_FOUND, "配置项不存在：" + configKey));
    }
}
