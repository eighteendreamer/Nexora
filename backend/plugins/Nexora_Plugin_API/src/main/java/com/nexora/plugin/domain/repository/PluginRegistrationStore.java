package com.nexora.plugin.domain.repository;

import com.nexora.plugin.domain.model.PluginRegistration;
import java.util.List;
import java.util.Optional;

/** 插件登记仓储（{@code platform.plugin_registration}）。 */
public interface PluginRegistrationStore {

    /**
     * 分页（按创建时间倒序）。
     *
     * @param extensionPoint 扩展点筛选（可空）
     * @param enabled        启用筛选（可空）
     * @param offset         偏移
     * @param limit          条数
     * @return 列表
     */
    List<PluginRegistration> findPage(String extensionPoint, Boolean enabled, int offset, int limit);

    /**
     * 计数。
     *
     * @param extensionPoint 扩展点筛选（可空）
     * @param enabled        启用筛选（可空）
     * @return 总数
     */
    long count(String extensionPoint, Boolean enabled);

    /**
     * 全部（⚠️ 只给「依赖检查」用 —— 登记表是十位数，内存过滤比 jsonb 包含查询更好维护）。
     *
     * @return 全部登记
     */
    List<PluginRegistration> findAll();

    /**
     * 按标识查。
     *
     * @param id 标识
     * @return 登记
     */
    Optional<PluginRegistration> findById(long id);

    /**
     * 按 pluginId 查。
     *
     * @param pluginId 插件标识
     * @return 登记
     */
    Optional<PluginRegistration> findByPluginId(String pluginId);

    /**
     * 插入。
     *
     * @param registration 聚合
     * @return 带标识的聚合
     */
    PluginRegistration insert(PluginRegistration registration);

    /**
     * 乐观锁更新。
     *
     * @param registration 聚合
     * @return 更新后的聚合；版本不匹配 → 空
     */
    Optional<PluginRegistration> updateWithVersion(PluginRegistration registration);

    /**
     * 删除。
     *
     * @param id 标识
     * @return 影响行数
     */
    int delete(long id);
}
