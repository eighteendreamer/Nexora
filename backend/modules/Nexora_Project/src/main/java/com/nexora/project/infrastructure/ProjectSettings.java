package com.nexora.project.infrastructure;

import com.nexora.core.config.ResolvedConfig;
import com.nexora.system.api.SystemConfigFacade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 本模块的配置读取（带默认值）。
 *
 * <p>唯一的配置入口：所有上限与分页默认值都从这里取，避免出现
 * 「有的地方会回落默认值、有的不会」——后者会让某个入口在配置缺失时拿到 0。
 *
 * <p><strong>M04 不可用时降级为默认值</strong>（{@code 01-module-design.md} §4.6.3 的
 * 类别 ②）：配置是<strong>增强</strong>而非核心约束，拿不到就用产品默认值，
 * 并记 WARN。写操作不因此失败——否则「系统配置模块挂了」会升级为「谁都不能加成员」。
 *
 * <p><strong>为什么不缓存</strong>：M04 的配置读取本身有缓存与失效链路
 * （{@code SysCacheInvalidationListener}），本模块再缓存一层会让「配置改了不生效」，
 * 而配置变更必须立刻生效（与数据范围快照不缓存同一理由）。
 */
@Component
public class ProjectSettings {

    private static final Logger log = LoggerFactory.getLogger(ProjectSettings.class);

    private final ObjectProvider<SystemConfigFacade> configFacadeProvider;

    /**
     * 构造配置读取器。
     *
     * @param configFacadeProvider M04 系统配置门面（可选依赖）
     */
    public ProjectSettings(ObjectProvider<SystemConfigFacade> configFacadeProvider) {
        this.configFacadeProvider = configFacadeProvider;
    }

    /**
     * 单项目成员上限。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int memberMaxCount(long tenantId) {
        return readInt(tenantId, ProjectConfigKeys.MEMBER_MAX_COUNT,
                ProjectConfigKeys.DEFAULT_MEMBER_MAX_COUNT);
    }

    /**
     * 单项目视图上限。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int viewMaxCount(long tenantId) {
        return readInt(tenantId, ProjectConfigKeys.VIEW_MAX_COUNT,
                ProjectConfigKeys.DEFAULT_VIEW_MAX_COUNT);
    }

    /**
     * 单项目文档链接上限。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int docLinkMaxCount(long tenantId) {
        return readInt(tenantId, ProjectConfigKeys.DOC_LINK_MAX_COUNT,
                ProjectConfigKeys.DEFAULT_DOC_LINK_MAX_COUNT);
    }

    /**
     * 列表默认分页大小。
     *
     * @param tenantId 租户标识
     * @return 分页大小
     */
    public int listPageSizeDefault(long tenantId) {
        return readInt(tenantId, ProjectConfigKeys.LIST_PAGE_SIZE_DEFAULT,
                ProjectConfigKeys.DEFAULT_LIST_PAGE_SIZE);
    }

    /**
     * 列表分页上限。
     *
     * @param tenantId 租户标识
     * @return 分页上限
     */
    public int listPageSizeMax(long tenantId) {
        return readInt(tenantId, ProjectConfigKeys.LIST_PAGE_SIZE_MAX,
                ProjectConfigKeys.DEFAULT_LIST_PAGE_SIZE_MAX);
    }

    /**
     * 读取整数配置，缺失或不可用时回落默认值。
     *
     * <p><strong>刻意不 try-catch 包裹调用</strong>：M04 的配置读取是同一进程内的本地库读，
     * 它抛异常说明数据库本身不可用——那种情况下整个请求都不该继续，
     * 把异常吞成「用默认值」会让「配置读不到」表现为「上限悄悄变了」。
     * 这里只处理「Facade 不存在」（裁剪部署）与「配置项未定义」两种<strong>可预期</strong>的缺失。
     *
     * @param tenantId     租户标识
     * @param key          配置键
     * @param defaultValue 默认值
     * @return 配置值
     */
    private int readInt(long tenantId, String key, int defaultValue) {
        SystemConfigFacade facade = configFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("系统配置模块不可用，配置 {} 回落默认值 {}（租户 {}）", key, defaultValue, tenantId);
            return defaultValue;
        }
        return facade.findInt(tenantId, key)
                .map(ResolvedConfig::value)
                .orElse(defaultValue);
    }
}
