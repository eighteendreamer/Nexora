package com.nexora.testcase.infrastructure;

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
 * 而 0 会被读成「不允许任何步骤 / 标签」。
 *
 * <p><strong>M04 不可用时降级为默认值</strong>：配置是<strong>增强</strong>而非核心约束，
 * 拿不到就用产品默认值，并记 WARN。写操作不因此失败——否则「系统配置模块挂了」
 * 会升级为「谁都不能建用例」。
 *
 * <p><strong>为什么不缓存</strong>：M04 的配置读取本身有缓存与失效链路
 * （{@code SysCacheInvalidationListener}），本模块再缓存一层会让「配置改了不生效」，
 * 而配置变更必须立刻生效（与 M06 的 {@code ProjectSettings}、M07 的
 * {@code RequirementSettings}、M08 的 {@code TaskSettings} 同一理由）。
 *
 * <p>⚠️ <strong>本类刻意不提供「层级策略 / 状态机 / 版本策略」的按租户构造</strong>：
 * 这些由 {@code ModuleConfiguration} 里的<strong>单例 bean</strong>承载
 * （{@code TestSuiteHierarchyPolicy} / {@code TestCaseStatusPolicy} /
 * {@code TestCaseVersionPolicy}）。若这里再按租户构造一份，就变成两份实例——
 * 而树深与快照字节上限还被库层 CHECK 钉死，
 * 配置写大只会在插入时撞上数据库约束（一个 500）而不是在写入前给出 400。
 * 因此本类只提供<strong>读取</strong>入口（供巡检与将来的结构性变更使用），
 * 策略实例保持单例。
 */
@Component("testCaseSettings")
public class TestCaseSettings {

    private static final Logger log = LoggerFactory.getLogger(TestCaseSettings.class);

    private final ObjectProvider<SystemConfigFacade> configFacadeProvider;

    /**
     * 构造配置读取器。
     *
     * @param configFacadeProvider M04 系统配置门面（可选依赖）
     */
    public TestCaseSettings(ObjectProvider<SystemConfigFacade> configFacadeProvider) {
        this.configFacadeProvider = configFacadeProvider;
    }

    /**
     * 列表分页上限。
     *
     * <p>调用方应再与领域层的上限取较小值：领域层把上限钉在 100，
     * 配置只能更严不能更宽。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int listPageSizeMax(long tenantId) {
        return readInt(tenantId, TestCaseConfigKeys.LIST_MAX_PAGE_SIZE,
                TestCaseConfigKeys.DEFAULT_LIST_MAX_PAGE_SIZE);
    }

    /**
     * 列表默认分页大小。
     *
     * @param tenantId 租户标识
     * @return 分页大小
     */
    public int listPageSizeDefault(long tenantId) {
        return readInt(tenantId, TestCaseConfigKeys.LIST_PAGE_SIZE_DEFAULT,
                TestCaseConfigKeys.DEFAULT_LIST_PAGE_SIZE);
    }

    /**
     * 套件树深上限。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int suiteMaxDepth(long tenantId) {
        return readInt(tenantId, TestCaseConfigKeys.SUITE_MAX_DEPTH,
                TestCaseConfigKeys.DEFAULT_SUITE_MAX_DEPTH);
    }

    /**
     * 一次移动允许影响的套件节点数上限（含被移动节点自己）。
     *
     * <p>⚠️ 与 {@link #suiteMaxDepth} 的差别不只是「值不同」：树深被库层 CHECK 钉死，
     * 而本项是<strong>纯应用层参数</strong>（库层表达不了「一次操作影响多少行」）——
     * 因此租户可以放心调大它，不会撞上数据库约束。
     *
     * @param tenantId 租户标识
     * @return 上限（节点数）
     */
    public int suiteMaxSubtreeSize(long tenantId) {
        int value = readInt(tenantId, TestCaseConfigKeys.SUITE_MAX_SUBTREE_SIZE,
                TestCaseConfigKeys.DEFAULT_SUITE_MAX_SUBTREE_SIZE);
        // ⚠️ `readInt` **不校验值**（它只处理「Facade 不存在」与「键未定义」两种缺失）。
        //    配成 0 / 负数会让**所有移动都被拒**（0 个节点也超限）——
        //    那是「配置写错」变成「业务全挂」，必须在读取处兜住。
        //    （同类风险在 `suiteMaxDepth` / `stepsMaxCount` 上也存在，但那是既有行为，
        //      本轮不擅自改动它们的语义。）
        if (value < 1) {
            log.warn("配置 {} 非法（{}，必须 ≥1），已回落默认值 {}（租户 {}）",
                    TestCaseConfigKeys.SUITE_MAX_SUBTREE_SIZE, value,
                    TestCaseConfigKeys.DEFAULT_SUITE_MAX_SUBTREE_SIZE, tenantId);
            return TestCaseConfigKeys.DEFAULT_SUITE_MAX_SUBTREE_SIZE;
        }
        return value;
    }

    /**
     * 单用例步骤数上限。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int stepsMaxCount(long tenantId) {
        return readInt(tenantId, TestCaseConfigKeys.STEPS_MAX_COUNT,
                TestCaseConfigKeys.DEFAULT_STEPS_MAX_COUNT);
    }

    /**
     * 单用例标签数上限。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int tagsMaxCount(long tenantId) {
        return readInt(tenantId, TestCaseConfigKeys.TAGS_MAX_COUNT,
                TestCaseConfigKeys.DEFAULT_TAGS_MAX_COUNT);
    }

    /**
     * 版本快照字节上限。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int versionMaxBytes(long tenantId) {
        return readInt(tenantId, TestCaseConfigKeys.VERSION_MAX_BYTES,
                TestCaseConfigKeys.DEFAULT_VERSION_MAX_BYTES);
    }

    /**
     * 单个附件的字节上限。
     *
     * <p>默认 20 MiB，与 M08 的
     * {@code nexora.task.attachment.max-size-bytes} <strong>对齐</strong>——
     * 同一平台的两个模块对「附件多大算合理」不该有两套答案。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int attachmentMaxSizeBytes(long tenantId) {
        return readInt(tenantId, TestCaseConfigKeys.ATTACHMENT_MAX_SIZE_BYTES,
                TestCaseConfigKeys.DEFAULT_ATTACHMENT_MAX_SIZE_BYTES);
    }

    /**
     * 可见项目集合的取用上限。
     *
     * @param tenantId 租户标识
     * @return 上限值
     */
    public int visibleProjectLimit(long tenantId) {
        return readInt(tenantId, TestCaseConfigKeys.VISIBLE_PROJECT_LIMIT,
                TestCaseConfigKeys.DEFAULT_VISIBLE_PROJECT_LIMIT);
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
