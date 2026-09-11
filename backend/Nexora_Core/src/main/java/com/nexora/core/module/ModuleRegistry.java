package com.nexora.core.module;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 模块注册中心。
 *
 * <p>对应实施文档 §10 的 Module Registry 与 §4.3 的热插拔能力：
 * 汇总平台已知模块及其启停状态，供菜单注册、权限注册与模块可用性校验使用。
 *
 * <p>本类不做持久化，初始状态来自 {@link ModuleProperties}；后续由 M04 System 模块
 * 提供持久化与运行时变更能力（AGENTS.md：可配置项应可运行时调整）。
 */
public class ModuleRegistry {

    private static final Logger log = LoggerFactory.getLogger(ModuleRegistry.class);

    private final Map<String, NexoraModule> modules = new ConcurrentHashMap<>();

    /**
     * 使用配置项初始化注册中心。
     *
     * @param properties 模块启停配置
     */
    public ModuleRegistry(ModuleProperties properties) {
        properties.getModules().forEach((name, setting) -> {
            String displayName = setting.getDisplayName() == null ? name : setting.getDisplayName();
            String artifact = (setting.getArtifact() == null || setting.getArtifact().isBlank())
                    ? toArtifactName(name)
                    : setting.getArtifact();
            register(new NexoraModule(name, artifact, displayName, setting.getOrder(), setting.isEnabled()));
        });
        log.info("模块注册中心初始化完成，已注册 {} 个模块", modules.size());
    }

    /**
     * 注册或覆盖一个模块。
     *
     * @param module 模块描述符
     */
    public void register(NexoraModule module) {
        modules.put(module.name(), module);
    }

    /**
     * 按短名查询模块。
     *
     * @param name 模块短名
     * @return 模块描述符
     */
    public Optional<NexoraModule> find(String name) {
        return Optional.ofNullable(modules.get(name));
    }

    /**
     * 按展示顺序返回全部模块。
     *
     * @return 模块列表
     */
    public List<NexoraModule> all() {
        return modules.values().stream()
                .sorted(Comparator.comparingInt(NexoraModule::order).thenComparing(NexoraModule::name))
                .toList();
    }

    /**
     * 判断模块是否启用。未注册的模块视为未启用。
     *
     * @param name 模块短名
     * @return 是否启用
     */
    public boolean isEnabled(String name) {
        NexoraModule module = modules.get(name);
        return module != null && module.enabled();
    }

    /**
     * 断言模块已启用，否则抛出 {@link ErrorCode#MODULE_DISABLED}。
     *
     * @param name 模块短名
     * @throws NexoraException 模块未注册或已禁用
     */
    public void requireEnabled(String name) {
        if (!isEnabled(name)) {
            throw new NexoraException(ErrorCode.MODULE_DISABLED, "模块 " + name + " 未启用，无法执行该操作");
        }
    }

    private static String toArtifactName(String name) {
        if (name == null || name.isBlank()) {
            return name;
        }
        return "Nexora_" + Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }
}
