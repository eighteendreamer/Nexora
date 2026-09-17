package com.nexora.system.adapter.input.web;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.system.adapter.input.web.dto.FeatureFlagResponse;
import com.nexora.system.adapter.input.web.dto.SetFeatureFlagRequest;
import com.nexora.system.application.FeatureFlagCommandService;
import com.nexora.system.application.FeatureFlagQueryService;
import com.nexora.system.application.command.SetFeatureFlagCommand;
import com.nexora.system.domain.SystemErrorCode;
import com.nexora.system.domain.model.FlagCode;
import com.nexora.system.domain.model.FlagResolution;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 功能开关接口。
 *
 * <p>对应 {@code 04-api-contract.md} §5，权限见 §11。
 *
 * <p><strong>租户标识一律取自 {@link TenantContext}</strong>：契约 §5 的写入请求体示例里
 * 带了 {@code tenantId}，本实现刻意不接收——写接口只接受上下文或路径参数里的租户
 * （契约 §1.2），放进请求体迟早会被透传成跨租户写入。
 *
 * <p><strong>响应必须带 {@code effective}</strong>：平台硬关时租户配置可能是
 * {@code true} 而 {@code effective} 是 {@code false}。把「配置值」与「最终是否生效」
 * 分开返回，管理界面才能告诉管理员「你开了，但平台关了，所以不生效」，
 * 而不是让他反复改配置并怀疑系统有 bug（决策 D25）。
 */
@Tag(name = "功能开关", description = "Feature Flag 的查询与设置")
@RestController
@RequestMapping("/api/v1/system/feature-flags")
public class FeatureFlagController {

    private final FeatureFlagCommandService commandService;
    private final FeatureFlagQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param commandService 功能开关写用例
     * @param queryService   功能开关读用例
     */
    public FeatureFlagController(
            FeatureFlagCommandService commandService, FeatureFlagQueryService queryService) {
        this.commandService = commandService;
        this.queryService = queryService;
    }

    /**
     * 查询当前租户的全部开关判定结果。
     *
     * @return 开关判定结果列表，含 {@code effective}
     */
    @Operation(summary = "查询功能开关列表")
    @RequiresPermission("system:config:view")
    @GetMapping
    public Result<List<FeatureFlagResponse>> list() {
        return Result.success(
                queryService.listFlags(TenantContext.requireId()).stream()
                        .map(FeatureFlagResponse::from)
                        .toList());
    }

    /**
     * 设置功能开关。
     *
     * <p>平台关闭时<strong>允许</strong>租户写入 {@code enabled = true}：意图需要被记录，
     * 管理界面才能明确告诉管理员「你开了，但平台关了，所以不生效」。
     *
     * <p>返回判定后的结果而不是写入值：管理界面需要立刻知道这个设置到底生不生效。
     *
     * @param code    开关编码
     * @param request 设置请求
     * @return 判定后的开关结果，含 {@code effective}
     */
    @Operation(summary = "设置功能开关")
    @RequiresPermission("system:config:manage")
    @PutMapping("/{code}")
    public Result<FeatureFlagResponse> set(
            @PathVariable String code, @Valid @RequestBody SetFeatureFlagRequest request) {
        long tenantId = TenantContext.requireId();
        String flagCode = FlagCode.of(code).value();
        commandService.setFlag(
                tenantId,
                new SetFeatureFlagCommand(flagCode, request.enabled(), request.description()));
        return Result.success(FeatureFlagResponse.from(requireResolution(tenantId, flagCode)));
    }

    /** 回查刚写入的开关，取其判定结果（判定只允许由 ConfigResolver 给出）。 */
    private FlagResolution requireResolution(long tenantId, String flagCode) {
        return queryService.listFlags(tenantId).stream()
                .filter(resolution -> flagCode.equals(resolution.code().value()))
                .findFirst()
                .orElseThrow(() -> new NexoraException(
                        SystemErrorCode.FLAG_NOT_FOUND, "功能开关不存在：" + flagCode));
    }
}
