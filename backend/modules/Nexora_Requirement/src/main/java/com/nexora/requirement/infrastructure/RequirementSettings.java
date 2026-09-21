package com.nexora.requirement.infrastructure;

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
 * 「有的地方会回落默认值、有的不会」——后者会让某个入口在配置缺失时拿到 0，
 * 而 0 会被读成「不允许任何子需求 / 附件」。
 *
 * <p><strong>M04 不可用时降级为默认值</strong>（{@code 01-module-design.md} §4.6.3
 * 的类别 ②）：配置是<strong>增强</strong>而非核心约束，拿不到就用产品默认值，
 * 并记 WARN。写操作不因此失败——否则「系统配置模块挂了」会升级为
 * 「谁都不能建需求」。
 *
 * <p><strong>为什么不缓存</strong>：M04 的配置读取本身有缓存与失效链路
 * （{@code SysCacheInvalidationListener}），本模块再缓存一层会让「配置改了不生效」，
 * 而配置变更必须立刻生效（与 M06 的 {@code ProjectSettings} 同一理由）。
 *
 * <p><strong>本类刻意不提供「层级策略」</strong>：树深与子数上限由
 * {@code RequirementHierarchyPolicy} 这个<strong>单例 bean</strong>承载
 * （{@code ModuleConfiguration} 里装配）。若这里再按租户构造一份策略，
 * 「同一规则只能有一个可信实现」就变成了两份实例——而树深还被库层
 * {@code ck_requirement_depth_range} 钉在 {@code 0..2}，配置写大只会在插入时
 * 撞上数据库约束（一个 500）而不是在移动前给出 409。因此这两项保持单例，
 * {@code ModuleConfiguration} 上的待办如实保留。
 */
@Component("requirementSettings")
public class RequirementSettings {

    private static final Logger log = LoggerFactory.getLogger(RequirementSettings.class);

    private final ObjectProvider<SystemConfigFacade> configFacadeProvider;

    /**
     * 构造配置读取器。
     *
     * @param configFacadeProvider M04 系统配置门面（可选依赖）
     */
    public RequirementSettings(ObjectProvider<SystemConfigFacade> configFacadeProvider) {
        this.configFacadeProvider = configFacadeProvider;
    }

    /**
     * 树深上限。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int treeMaxDepth(long tenantId) {
        return readInt(tenantId, RequirementConfigKeys.TREE_MAX_DEPTH,
                RequirementConfigKeys.DEFAULT_TREE_MAX_DEPTH);
    }

    /**
     * 单父需求的子需求数上限。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int childrenMaxCount(long tenantId) {
        return readInt(tenantId, RequirementConfigKeys.CHILDREN_MAX_COUNT,
                RequirementConfigKeys.DEFAULT_CHILDREN_MAX_COUNT);
    }

    /**
     * 单个附件的大小上限（字节）。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int attachmentMaxSizeBytes(long tenantId) {
        return readInt(tenantId, RequirementConfigKeys.ATTACHMENT_MAX_SIZE_BYTES,
                RequirementConfigKeys.DEFAULT_ATTACHMENT_MAX_SIZE_BYTES);
    }

    /**
     * 单条需求的附件数上限。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int attachmentMaxCount(long tenantId) {
        return readInt(tenantId, RequirementConfigKeys.ATTACHMENT_MAX_COUNT,
                RequirementConfigKeys.DEFAULT_ATTACHMENT_MAX_COUNT);
    }

    /**
     * 评论正文长度上限。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int commentMaxLength(long tenantId) {
        return readInt(tenantId, RequirementConfigKeys.COMMENT_MAX_LENGTH,
                RequirementConfigKeys.DEFAULT_COMMENT_MAX_LENGTH);
    }

    /**
     * 可见项目集合的取用上限。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int visibleProjectLimit(long tenantId) {
        return readInt(tenantId, RequirementConfigKeys.VISIBLE_PROJECT_LIMIT,
                RequirementConfigKeys.DEFAULT_VISIBLE_PROJECT_LIMIT);
    }

    /**
     * 列表默认分页大小。
     *
     * @param tenantId 租户标识
     * @return 分页大小
     */
    public int listPageSizeDefault(long tenantId) {
        return readInt(tenantId, RequirementConfigKeys.LIST_PAGE_SIZE_DEFAULT,
                RequirementConfigKeys.DEFAULT_LIST_PAGE_SIZE);
    }

    /**
     * 列表分页上限。
     *
     * @param tenantId 租户标识
     * @return 分页上限
     */
    public int listPageSizeMax(long tenantId) {
        return readInt(tenantId, RequirementConfigKeys.LIST_PAGE_SIZE_MAX,
                RequirementConfigKeys.DEFAULT_LIST_PAGE_SIZE_MAX);
    }

    /**
     * 树视图的节点数保护阈值。
     *
     * @param tenantId 租户标识
     * @return 阈值
     */
    public int treeNodeLimit(long tenantId) {
        return readInt(tenantId, RequirementConfigKeys.TREE_NODE_LIMIT,
                RequirementConfigKeys.DEFAULT_TREE_NODE_LIMIT);
    }

    /**
     * 读取整数配置，缺失或不可用时回落默认值。
     *
     * <p><strong>刻意不 try-catch 包裹调用</strong>：M04 的配置读取是同一进程内的本地库读，
     * 它抛异常说明数据库本身不可用——那种情况下整个请求都不该继续，
     * 把异常吞成「用默认值」会让「配置读不到」表现为「上限悄悄变了」。
     * 这里只处理「Facade 不存在」（裁剪部署）与「配置项未定义」两种<strong>可预期</strong>
     * 的缺失。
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
