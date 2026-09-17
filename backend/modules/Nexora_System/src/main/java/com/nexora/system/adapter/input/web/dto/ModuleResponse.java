package com.nexora.system.adapter.input.web.dto;

import com.nexora.system.domain.model.ModuleRegistration;

/**
 * 模块注册响应。
 *
 * <p>对应 {@code 04-api-contract.md} §3。{@code enabled} 是<strong>库里记录的启停状态</strong>，
 * 不是运行期的模块注册表——管理界面需要的是「我上次设置的是什么」。
 *
 * @param moduleName  模块短名
 * @param artifact    对外名称（{@code Nexora_XXX}）
 * @param displayName 显示名
 * @param sortOrder   展示顺序
 * @param enabled     是否启用
 * @param builtIn     是否内置
 * @param coreModule  是否核心模块（核心模块不可停用）
 */
public record ModuleResponse(
        String moduleName,
        String artifact,
        String displayName,
        int sortOrder,
        boolean enabled,
        boolean builtIn,
        boolean coreModule) {

    /**
     * 由领域注册信息转换。
     *
     * @param registration 模块注册信息
     * @return 模块响应
     */
    public static ModuleResponse from(ModuleRegistration registration) {
        return new ModuleResponse(
                registration.moduleName(),
                registration.artifact(),
                registration.displayName(),
                registration.sortOrder(),
                registration.enabled(),
                registration.builtIn(),
                ModuleRegistration.CORE_MODULE.equals(registration.moduleName()));
    }
}
