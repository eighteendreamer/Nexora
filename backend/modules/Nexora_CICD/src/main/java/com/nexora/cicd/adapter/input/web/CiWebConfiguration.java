package com.nexora.cicd.adapter.input.web;

import com.nexora.core.module.ModuleGuardInterceptor;
import com.nexora.core.module.ModuleRegistry;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * CI/CD 的 Web 接线（只注册一个拦截器：{@link ModuleGuardInterceptor}）。
 *
 * <h2>⚠️ 模块启停守卫（平台统一实现——Core 的 {@code ModuleGuardInterceptor}）</h2>
 * <p>模块被停用（{@code nexora.modules.cicd.enabled=false}）后：**读放行、写拒绝**
 * （{@code MODULE_DISABLED}）——webhook 触发也算写（它产生 run）。
 *
 * <p>⚠️ **如实登记（2026-10-13）**：M10–M17 七个模块**没有注册本守卫**
 * （只有 M01–M04、M06–M08 六个早期模块注册了）——即「停用模块后其写接口仍可用」
 * 是那七个模块的现状。M14 按 Core 的文档模式**注册**（不复制别人的缺口），
 * 并把平台级缺口登记为 `docs/OPEN-DECISIONS.md` 的 **O-53**（待拍板是否补齐其余模块）。
 */
@Configuration(value = "ciWebConfiguration", proxyBeanMethods = false)
public class CiWebConfiguration implements WebMvcConfigurer {

    private final ModuleRegistry moduleRegistry;

    /**
     * 构造。
     *
     * @param moduleRegistry 模块注册中心（Core）
     */
    public CiWebConfiguration(ModuleRegistry moduleRegistry) {
        this.moduleRegistry = moduleRegistry;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 路径范围限定本模块的 API 前缀——不写 /api/v1/**（那会「一个模块的启停影响所有人」）
        registry.addInterceptor(new ModuleGuardInterceptor("cicd", moduleRegistry))
                .addPathPatterns("/api/v1/ci/**");
    }
}
