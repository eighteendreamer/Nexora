package com.nexora.tenant.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.CurrentOperatorResolver;
import com.nexora.core.security.RequiresPermission;
import com.nexora.tenant.adapter.input.web.dto.FeatureResponse;
import com.nexora.tenant.adapter.input.web.dto.PutFeatureRequest;
import com.nexora.tenant.adapter.input.web.dto.PutSettingRequest;
import com.nexora.tenant.adapter.input.web.dto.ResolvedFeatureResponse;
import com.nexora.tenant.adapter.input.web.dto.ResolvedSettingResponse;
import com.nexora.tenant.adapter.input.web.dto.SettingResponse;
import com.nexora.tenant.application.TenantCommandService;
import com.nexora.tenant.application.TenantQueryService;
import com.nexora.tenant.application.command.PutTenantFeatureCommand;
import com.nexora.tenant.application.command.PutTenantSettingCommand;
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
import org.springframework.web.bind.annotation.RestController;

/**
 * 租户配置与功能开关接口。
 *
 * <p>对应 {@code 04-api-contract.md} 第 3、4 节。
 */
@Tag(name = "租户配置", description = "租户级配置与功能开关")
@RestController
@RequestMapping("/api/v1/tenants/{tenantId}")
public class TenantConfigurationController {

    private final TenantCommandService commandService;
    private final TenantQueryService queryService;
    private final CurrentOperatorResolver operatorResolver;

    /** 作用域守卫（平台级可跨租户；租户级只能碰自己的）。 */
    private final TenantScopeGuard scopeGuard;

    public TenantConfigurationController(
            TenantCommandService commandService,
            TenantQueryService queryService,
            CurrentOperatorResolver operatorResolver,
            TenantScopeGuard scopeGuard) {
        this.commandService = commandService;
        this.queryService = queryService;
        this.operatorResolver = operatorResolver;
        this.scopeGuard = scopeGuard;
    }

    // ------------------------------------------------------------ 配置

    /**
     * 查询租户配置的完整生效视图（默认值 与 覆盖值的并集，含来源）。
     *
     * @param tenantId 租户标识
     * @return 配置项列表
     */
    @Operation(summary = "查询租户配置")
    @RequiresPermission("tenant:setting:view")
    @GetMapping("/settings")
    public Result<List<ResolvedSettingResponse>> listSettings(@PathVariable long tenantId) {
        this.scopeGuard.requireAccessible(tenantId);
        return Result.success(queryService.listSettings(tenantId).stream()
                .map(ResolvedSettingResponse::from)
                .toList());
    }

    /**
     * 写入租户配置。
     *
     * @param tenantId 租户标识
     * @param key      配置键
     * @param request  写入请求
     * @return 配置项
     */
    @Operation(summary = "写入租户配置")
    @RequiresPermission("tenant:setting:update")
    @PutMapping("/settings/{key}")
    public Result<SettingResponse> putSetting(
            @PathVariable long tenantId,
            @PathVariable String key,
            @Valid @RequestBody PutSettingRequest request) {
        this.scopeGuard.requireAccessible(tenantId);
        return Result.success(SettingResponse.from(commandService.putSetting(
                tenantId,
                new PutTenantSettingCommand(key, request.value(), request.valueType()),
                operatorResolver.resolve())));
    }

    /**
     * 删除租户配置，删除后回退到默认值。
     *
     * @param tenantId 租户标识
     * @param key      配置键
     * @return 是否确实删除了记录
     */
    @Operation(summary = "删除租户配置")
    @RequiresPermission("tenant:setting:update")
    @DeleteMapping("/settings/{key}")
    public Result<Boolean> deleteSetting(
            @PathVariable long tenantId, @PathVariable String key) {
        this.scopeGuard.requireAccessible(tenantId);
        return Result.success(
                commandService.deleteSetting(tenantId, key, operatorResolver.resolve()));
    }

    /**
     * 解析配置的生效值（含来源）。
     *
     * @param tenantId 租户标识
     * @param key      配置键
     * @return 解析结果
     */
    @Operation(summary = "解析租户配置")
    @RequiresPermission("tenant:setting:view")
    @GetMapping("/settings/{key}/resolved")
    public Result<ResolvedSettingResponse> resolveSetting(
            @PathVariable long tenantId, @PathVariable String key) {
        this.scopeGuard.requireAccessible(tenantId);
        return Result.success(
                ResolvedSettingResponse.from(queryService.resolveSetting(tenantId, key)));
    }

    // ------------------------------------------------------------ 开关

    /**
     * 查询租户开关的完整生效视图（默认值 与 覆盖值的并集，含来源）。
     *
     * @param tenantId 租户标识
     * @return 开关列表
     */
    @Operation(summary = "查询租户功能开关")
    @RequiresPermission("tenant:feature:view")
    @GetMapping("/features")
    public Result<List<ResolvedFeatureResponse>> listFeatures(@PathVariable long tenantId) {
        this.scopeGuard.requireAccessible(tenantId);
        return Result.success(queryService.listFeatures(tenantId).stream()
                .map(ResolvedFeatureResponse::from)
                .toList());
    }

    /**
     * 写入租户功能开关。
     *
     * @param tenantId   租户标识
     * @param featureKey 开关标识
     * @param request    写入请求
     * @return 开关
     */
    @Operation(summary = "写入租户功能开关")
    @RequiresPermission("tenant:feature:update")
    @PutMapping("/features/{featureKey}")
    public Result<FeatureResponse> putFeature(
            @PathVariable long tenantId,
            @PathVariable String featureKey,
            @Valid @RequestBody PutFeatureRequest request) {
        this.scopeGuard.requireAccessible(tenantId);
        return Result.success(FeatureResponse.from(commandService.putFeature(
                tenantId,
                new PutTenantFeatureCommand(featureKey, request.enabled(), request.config()),
                operatorResolver.resolve())));
    }

    /**
     * 解析功能开关的生效状态（含来源）。
     *
     * @param tenantId   租户标识
     * @param featureKey 开关标识
     * @return 解析结果
     */
    @Operation(summary = "解析租户功能开关")
    @RequiresPermission("tenant:feature:view")
    @GetMapping("/features/{featureKey}/resolved")
    public Result<ResolvedFeatureResponse> resolveFeature(
            @PathVariable long tenantId, @PathVariable String featureKey) {
        this.scopeGuard.requireAccessible(tenantId);
        return Result.success(
                ResolvedFeatureResponse.from(queryService.resolveFeature(tenantId, featureKey)));
    }
}
