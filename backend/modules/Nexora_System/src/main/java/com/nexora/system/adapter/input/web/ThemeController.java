package com.nexora.system.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.core.tenant.TenantContext;
import com.nexora.system.adapter.input.web.dto.ThemeResponse;
import com.nexora.system.adapter.input.web.dto.UpdateThemeRequest;
import com.nexora.system.application.ThemeCommandService;
import com.nexora.system.application.ThemeQueryService;
import com.nexora.system.application.command.UpdateThemeCommand;
import com.nexora.system.domain.model.Theme;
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
 * 主题接口。
 *
 * <p>对应 {@code 04-api-contract.md} §9，权限见 §11
 * （读 {@code system:config:view}、写 {@code system:config:manage}）。
 *
 * <p><strong>租户标识一律取自 {@link TenantContext}</strong>：主题是两级配置，
 * 让客户端传 {@code tenantId} 等于开放跨租户改写别人的品牌主题（契约 §1.2）。
 *
 * <p><strong>只提供查询与保存，不提供新建 / 删除</strong>：主题是「平台定义的展示契约」，
 * 由启动初始化器补齐默认主题，租户只能覆盖其变量。开放新建会让主题编码失去约束，
 * 开放删除则会把租户打回空列表——而契约 §9 也没有这两条路径。
 *
 * <p>变量白名单校验在领域层（{@code ThemeVariables}），越界返回
 * {@code SYS_THEME_VARIABLE_NOT_ALLOWED}。**不支持任意 CSS**：那些值会被前端
 * 直接写进内联样式，放开就等于开了任意 CSS 注入的口子（决策 D7 / D42）。
 */
@Tag(name = "主题", description = "两级主题的查询与变量保存")
@RestController
@RequestMapping("/api/v1/system/themes")
public class ThemeController {

    private final ThemeCommandService commandService;
    private final ThemeQueryService queryService;

    /**
     * 构造控制器。
     *
     * @param commandService 主题写用例
     * @param queryService   主题读用例
     */
    public ThemeController(ThemeCommandService commandService, ThemeQueryService queryService) {
        this.commandService = commandService;
        this.queryService = queryService;
    }

    /**
     * 查询当前租户可见的主题列表（平台默认主题 ∪ 租户覆盖，同码租户优先）。
     *
     * @return 主题列表
     */
    @Operation(summary = "查询主题列表")
    @RequiresPermission("system:config:view")
    @GetMapping
    public Result<List<ThemeResponse>> list() {
        return Result.success(
                queryService.listThemes(TenantContext.requireId()).stream()
                        .map(ThemeResponse::from)
                        .toList());
    }

    /**
     * 保存主题变量（含租户覆盖）。
     *
     * <p>返回落库后的完整主题而不是写入值：前端保存后要立刻用最新变量重绘预览，
     * 而「空值被丢弃、键被规范化」这两步只有落库后的结果才反映得出来。
     *
     * @param themeCode 主题编码
     * @param request   更新请求
     * @return 更新后的主题
     */
    @Operation(summary = "保存主题变量")
    @RequiresPermission("system:config:manage")
    @PutMapping("/{themeCode}")
    public Result<ThemeResponse> update(
            @PathVariable String themeCode, @Valid @RequestBody UpdateThemeRequest request) {
        Theme saved = commandService.updateTheme(
                TenantContext.requireId(),
                themeCode,
                new UpdateThemeCommand(request.name(), request.variables()));
        return Result.success(ThemeResponse.from(saved));
    }
}
