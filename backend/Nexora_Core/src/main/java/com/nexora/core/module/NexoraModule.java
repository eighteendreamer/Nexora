package com.nexora.core.module;

/**
 * 模块描述符。
 *
 * <p>对应实施文档 §4.3「热插拔」：业务模块支持 enabled/disabled，
 * 前端菜单与权限随之动态注册。名称统一使用 {@code Nexora_<模块名称>} 口径
 * （见 AGENTS.md 命名规则），此处 {@link #name()} 为模块的短名（如 {@code tenant}），
 * {@link #artifact()} 为对外名称（如 {@code Nexora_Tenant}）。
 *
 * @param name        模块短名，用于配置与依赖声明
 * @param artifact    对外名称，遵循 {@code Nexora_<模块名称>}
 * @param displayName 中文显示名，用于菜单与页面标题
 * @param order       展示顺序
 * @param enabled     是否启用
 */
public record NexoraModule(String name, String artifact, String displayName, int order, boolean enabled) {

    /**
     * 返回一个启用状态被覆盖的副本。
     *
     * @param newEnabled 新的启用状态
     * @return 新的模块描述符
     */
    public NexoraModule withEnabled(boolean newEnabled) {
        return new NexoraModule(name, artifact, displayName, order, newEnabled);
    }
}
