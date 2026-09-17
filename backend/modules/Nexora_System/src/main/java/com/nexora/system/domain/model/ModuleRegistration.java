package com.nexora.system.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import java.util.Objects;

/**
 * 模块注册与启停。
 *
 * <p>只负责**持久化启停状态**并驱动 {@code ModuleRegistry}；各模块自己的守卫
 * （被禁用时拒绝写操作）仍归各模块——谁被关掉谁负责拒绝。
 *
 * @param moduleName  模块短名
 * @param artifact    对外名称（Nexora_XXX）
 * @param displayName 显示名
 * @param sortOrder   展示顺序
 * @param enabled     是否启用
 * @param builtIn     是否内置
 */
public record ModuleRegistration(
        String moduleName,
        String artifact,
        String displayName,
        int sortOrder,
        boolean enabled,
        boolean builtIn) {

    /** 核心模块短名，不可停用。 */
    public static final String CORE_MODULE = "core";

    public ModuleRegistration {
        Objects.requireNonNull(moduleName, "模块短名不能为空");
        if (moduleName.isBlank()) {
            throw new NexoraException(SystemErrorCode.CONFIG_VALUE_INVALID, "模块短名不能为空");
        }
    }

    /**
     * 构造模块注册信息。
     *
     * @param moduleName  短名
     * @param artifact    对外名称
     * @param displayName 显示名
     * @param sortOrder   顺序
     * @param enabled     是否启用
     * @param builtIn     是否内置
     * @return 注册信息
     */
    public static ModuleRegistration of(
            String moduleName,
            String artifact,
            String displayName,
            int sortOrder,
            boolean enabled,
            boolean builtIn) {
        return new ModuleRegistration(moduleName, artifact, displayName, sortOrder, enabled, builtIn);
    }

    /**
     * 断言可以停用。
     *
     * <p>核心模块不可停用：它是所有模块的基础，停掉它等于整个系统不可用。
     *
     * @throws NexoraException 不允许停用时
     */
    public void assertCanDisable() {
        if (CORE_MODULE.equals(moduleName)) {
            throw new NexoraException(SystemErrorCode.MODULE_CORE_IMMUTABLE, "核心模块不可停用");
        }
    }

    /**
     * 切换启停状态。
     *
     * @param target 目标状态
     * @return 切换后的注册信息
     */
    public ModuleRegistration toggle(boolean target) {
        if (!target) {
            assertCanDisable();
        }
        return new ModuleRegistration(moduleName, artifact, displayName, sortOrder, target, builtIn);
    }
}
