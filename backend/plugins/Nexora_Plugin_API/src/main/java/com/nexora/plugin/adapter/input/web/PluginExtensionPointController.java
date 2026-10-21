package com.nexora.plugin.adapter.input.web;

import com.nexora.core.common.response.Result;
import com.nexora.core.security.RequiresPermission;
import com.nexora.plugin.application.PluginQueryService;
import com.nexora.plugin.application.PluginViews;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 扩展点目录端点（{@code 04} §2.1 的端点 1 —— <b>只读</b>）。
 *
 * <h2>⚠️ 为什么没有 POST / PATCH / DELETE</h2>
 * <p>加一个扩展点 = 有模块**声明**了它 = 改代码 + 改文档（{@code 02} §一）。
 * 一个「可以在界面上新增扩展点」的接口，会让人以为「加扩展点不用改代码」——
 * 而那是不可能的：没有实现者的扩展点是一个空壳。
 */
@Tag(name = "插件扩展点", description = "7 个内置扩展点目录（只读）")
@RestController
@RequestMapping("/api/v1/plugins/extension-points")
public class PluginExtensionPointController {

    private final PluginQueryService queryService;

    /**
     * 构造。
     *
     * @param queryService 读服务
     */
    public PluginExtensionPointController(PluginQueryService queryService) {
        this.queryService = queryService;
    }

    /**
     * 目录（端点 1）。
     *
     * @return 列表（含各自登记数）
     */
    @GetMapping
    @RequiresPermission("plugin:view")
    @Operation(summary = "扩展点目录（含各扩展点的登记数 / 可用数）")
    public Result<List<PluginViews.ExtensionPointView>> list() {
        return Result.success(queryService.extensionPoints());
    }
}
