package com.nexora.task.infrastructure;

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
 * 而 0 会被读成「不允许任何关联 / 附件」。
 *
 * <p><strong>M04 不可用时降级为默认值</strong>：配置是<strong>增强</strong>而非核心约束，
 * 拿不到就用产品默认值，并记 WARN。写操作不因此失败——否则「系统配置模块挂了」
 * 会升级为「谁都不能建任务」。
 *
 * <p><strong>为什么不缓存</strong>：M04 的配置读取本身有缓存与失效链路
 * （{@code SysCacheInvalidationListener}），本模块再缓存一层会让「配置改了不生效」，
 * 而配置变更必须立刻生效（与 M06 的 {@code ProjectSettings}、M07 的
 * {@code RequirementSettings} 同一理由）。
 *
 * <p><strong>本类刻意不提供「层级策略 / 工时策略 / 关联上限」的按租户构造</strong>：
 * 这三项由 {@code ModuleConfiguration} 里的<strong>单例 bean</strong>承载
 * （{@code TaskHierarchyPolicy} / {@code TaskWorkLogPolicy} / {@code TaskLinkPolicy}）。
 * 若这里再按租户构造一份，就变成两份实例——而树深与单条工时还被库层 CHECK 钉死，
 * 配置写大只会在插入时撞上数据库约束（一个 500）而不是在写入前给出 400。
 * 因此本类只提供<strong>读取</strong>入口（供巡检与将来的结构性变更使用），
 * 策略实例保持单例。
 */
@Component("taskSettings")
public class TaskSettings {

    private static final Logger log = LoggerFactory.getLogger(TaskSettings.class);

    private final ObjectProvider<SystemConfigFacade> configFacadeProvider;

    /**
     * 构造配置读取器。
     *
     * @param configFacadeProvider M04 系统配置门面（可选依赖）
     */
    public TaskSettings(ObjectProvider<SystemConfigFacade> configFacadeProvider) {
        this.configFacadeProvider = configFacadeProvider;
    }

    /**
     * 树深上限。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int treeMaxDepth(long tenantId) {
        return readInt(tenantId, TaskConfigKeys.TREE_MAX_DEPTH,
                TaskConfigKeys.DEFAULT_TREE_MAX_DEPTH);
    }

    /**
     * 是否要求「确认人 ≠ 负责人」（四眼原则）。
     *
     * @param tenantId 租户标识
     * @return 要求返回 {@code true}
     */
    public boolean requireDistinctVerifier(long tenantId) {
        return readBoolean(tenantId, TaskConfigKeys.VERIFICATION_REQUIRE_DISTINCT_VERIFIER,
                TaskConfigKeys.DEFAULT_VERIFICATION_REQUIRE_DISTINCT_VERIFIER);
    }

    /**
     * 单条任务可关联的需求数上限。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int maxRequirementsPerTask(long tenantId) {
        return readInt(tenantId, TaskConfigKeys.LINK_MAX_REQUIREMENTS_PER_TASK,
                TaskConfigKeys.DEFAULT_LINK_MAX_REQUIREMENTS_PER_TASK);
    }

    /**
     * 单条任务可挂的标签数上限。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int maxLabelsPerTask(long tenantId) {
        return readInt(tenantId, TaskConfigKeys.LABEL_MAX_PER_TASK,
                TaskConfigKeys.DEFAULT_LABEL_MAX_PER_TASK);
    }

    /**
     * 单个附件的大小上限（字节）。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int attachmentMaxSizeBytes(long tenantId) {
        return readInt(tenantId, TaskConfigKeys.ATTACHMENT_MAX_SIZE_BYTES,
                TaskConfigKeys.DEFAULT_ATTACHMENT_MAX_SIZE_BYTES);
    }

    /**
     * 列表分页上限。
     *
     * <p>调用方应再与领域层的 {@code TaskQuery.MAX_PAGE_SIZE} 取较小值：
     * 领域层把上限钉在 100，配置只能更严不能更宽。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int listPageSizeMax(long tenantId) {
        return readInt(tenantId, TaskConfigKeys.LIST_MAX_PAGE_SIZE,
                TaskConfigKeys.DEFAULT_LIST_MAX_PAGE_SIZE);
    }

    /**
     * 单条工时的最大小时数。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int workLogMaxHoursPerEntry(long tenantId) {
        return readInt(tenantId, TaskConfigKeys.WORKLOG_MAX_HOURS_PER_ENTRY,
                TaskConfigKeys.DEFAULT_WORKLOG_MAX_HOURS_PER_ENTRY);
    }

    /**
     * 可见项目集合的取用上限。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int visibleProjectLimit(long tenantId) {
        return readInt(tenantId, TaskConfigKeys.VISIBLE_PROJECT_LIMIT,
                TaskConfigKeys.DEFAULT_VISIBLE_PROJECT_LIMIT);
    }

    /**
     * 列表默认分页大小。
     *
     * @param tenantId 租户标识
     * @return 分页大小
     */
    public int listPageSizeDefault(long tenantId) {
        return readInt(tenantId, TaskConfigKeys.LIST_PAGE_SIZE_DEFAULT,
                TaskConfigKeys.DEFAULT_LIST_PAGE_SIZE);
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

    /**
     * 读取布尔配置，缺失或不可用时回落默认值。
     *
     * @param tenantId     租户标识
     * @param key          配置键
     * @param defaultValue 默认值
     * @return 配置值
     */
    private boolean readBoolean(long tenantId, String key, boolean defaultValue) {
        SystemConfigFacade facade = configFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("系统配置模块不可用，配置 {} 回落默认值 {}（租户 {}）", key, defaultValue, tenantId);
            return defaultValue;
        }
        return facade.findBoolean(tenantId, key)
                .map(ResolvedConfig::value)
                .orElse(defaultValue);
    }
}
