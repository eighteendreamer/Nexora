package com.nexora.plugin.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.PageResult;
import com.nexora.plugin.domain.PluginErrorCode;
import com.nexora.plugin.domain.model.PluginExtensionPoint;
import com.nexora.plugin.domain.model.PluginRegistration;
import com.nexora.plugin.domain.repository.PluginExtensionPointStore;
import com.nexora.plugin.domain.repository.PluginRegistrationStore;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 本模块的读操作（{@code 04} 的 GET 端点）。
 *
 * <p>⚠️ 「扩展点下没有插件」是 <b>200 + 空列表</b>，不是 404（{@code MEMORY.md} 4.5）。
 */
@Component("pluginQueryService")
public class PluginQueryService {

    /** 分页上限（⚠️ 本模块没有配置键 —— 硬编码一个安全上限，`01` D2310）。 */
    public static final int MAX_PAGE_SIZE = 100;

    private final PluginExtensionPointStore extensionPointStore;

    private final PluginRegistrationStore registrationStore;

    /**
     * 构造。
     *
     * @param extensionPointStore 扩展点仓储
     * @param registrationStore   登记仓储
     */
    public PluginQueryService(
            PluginExtensionPointStore extensionPointStore,
            PluginRegistrationStore registrationStore) {
        this.extensionPointStore = extensionPointStore;
        this.registrationStore = registrationStore;
    }

    /**
     * 扩展点目录（含各自登记数）。
     *
     * @return 列表
     */
    @Transactional(readOnly = true)
    public List<PluginViews.ExtensionPointView> extensionPoints() {
        List<PluginRegistration> all = registrationStore.findAll();
        return extensionPointStore.findAll().stream()
                .map(point -> PluginViews.ExtensionPointView.of(
                        point,
                        countByExtensionPoint(all, point, null),
                        countByExtensionPoint(all, point, Boolean.TRUE)))
                .toList();
    }

    /**
     * 登记分页。
     *
     * @param extensionPoint 扩展点筛选（可空）
     * @param enabled        启用筛选（可空）
     * @param page           页码
     * @param pageSize       每页条数
     * @return 分页
     */
    @Transactional(readOnly = true)
    public PageResult<PluginViews.RegistrationView> page(
            String extensionPoint, Boolean enabled, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, pageSize), MAX_PAGE_SIZE);
        return PageResult.of(
                registrationStore.findPage(
                                extensionPoint, enabled, (safePage - 1) * safeSize, safeSize)
                        .stream().map(PluginViews.RegistrationView::of).toList(),
                safePage, safeSize, registrationStore.count(extensionPoint, enabled));
    }

    /**
     * 详情。
     *
     * @param id 标识
     * @return 视图
     * @throws NexoraException 不存在（404）
     */
    @Transactional(readOnly = true)
    public PluginViews.RegistrationView detail(long id) {
        return PluginViews.RegistrationView.of(registrationStore.findById(id).orElseThrow(
                () -> new NexoraException(PluginErrorCode.PLUGIN_NOT_FOUND, "插件登记不存在")));
    }

    private static long countByExtensionPoint(
            List<PluginRegistration> all, PluginExtensionPoint point, Boolean enabled) {
        return all.stream()
                .filter(item -> item.extensionPointCode().value().equals(point.code().value()))
                .filter(item -> enabled == null || item.enabled() == enabled)
                .count();
    }
}
