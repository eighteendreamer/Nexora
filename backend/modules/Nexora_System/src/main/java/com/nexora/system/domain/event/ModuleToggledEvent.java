package com.nexora.system.domain.event;

import java.time.Instant;

/**
 * 模块启停事件。
 *
 * <p>订阅方：M00 Core（刷新 {@code ModuleRegistry}）、M05 Audit。
 *
 * <p><strong>本模块只写库与发事件，真正让「模块被禁用」生效的是 M00 刷新注册表</strong>
 * （{@code 01-module-design.md} §2.2）：各模块自己的写守卫仍归各模块——
 * 谁被关掉谁负责拒绝，本模块不去替别人拦请求。
 *
 * @param moduleName 模块短名
 * @param enabled    目标状态
 * @param occurredAt 发生时间
 */
public record ModuleToggledEvent(String moduleName, boolean enabled, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param moduleName 模块短名
     * @param enabled    目标状态
     * @return 模块启停事件
     */
    public static ModuleToggledEvent of(String moduleName, boolean enabled) {
        return new ModuleToggledEvent(moduleName, enabled, Instant.now());
    }
}
