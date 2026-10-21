package com.nexora.plugin.domain.repository;

import com.nexora.plugin.domain.model.PluginExtensionPoint;
import java.util.List;
import java.util.Optional;

/**
 * 扩展点仓储（{@code platform.plugin_extension_point} —— <b>只读</b>）。
 *
 * <p>⚠️ 没有 {@code insert} / {@code update}：扩展点由迁移脚本种入（{@code 02} §一）。
 */
public interface PluginExtensionPointStore {

    /**
     * 全部扩展点（按 code 升序）。
     *
     * @return 列表（v1 恒 7 条）
     */
    List<PluginExtensionPoint> findAll();

    /**
     * 按 code 查。
     *
     * @param code 编码
     * @return 扩展点
     */
    Optional<PluginExtensionPoint> findByCode(String code);
}
