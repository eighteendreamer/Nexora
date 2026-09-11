package com.nexora;

import com.nexora.core.common.response.Result;
import com.nexora.core.module.ModuleRegistry;
import com.nexora.core.module.NexoraModule;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 平台信息接口。
 *
 * <p>用于验证 M00 基础工程的可运行性：统一响应体（实施文档 §45）、
 * TraceId 透传（§44）、模块注册中心（§10 Module Registry）。
 *
 * <p>本类位于主包 {@code com.nexora} 下，属于应用自身而非某个应用模块。
 */
@Tag(name = "平台信息", description = "平台基础信息与模块注册状态")
@RestController
@RequestMapping("/api/v1/platform")
public class PlatformInfoController {

    private final ModuleRegistry moduleRegistry;

    public PlatformInfoController(ModuleRegistry moduleRegistry) {
        this.moduleRegistry = moduleRegistry;
    }

    /**
     * 存活探针，用于验证统一响应体与 TraceId 链路。
     *
     * @return 固定文案
     */
    @Operation(summary = "存活探针")
    @GetMapping("/ping")
    public Result<String> ping() {
        return Result.success("pong");
    }

    /**
     * 查询已注册模块及其启停状态。
     *
     * @return 模块列表
     */
    @Operation(summary = "查询已注册模块")
    @GetMapping("/modules")
    public Result<List<NexoraModule>> modules() {
        return Result.success(moduleRegistry.all());
    }
}
