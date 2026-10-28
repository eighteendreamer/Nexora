package com.nexora.testcase.infrastructure;

import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.system.api.DictionaryFacade;
import com.nexora.system.api.DictionaryItemSnapshot;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/**
 * M04 系统门面的适配器：<strong>PRIORITY 字典的标签解析（纯读）</strong>。
 *
 * <p>⚠️ <strong>本适配器刻意只包 {@code DictionaryFacade}，且只用 {@code PRIORITY}</strong>：
 *
 * <table border="1">
 *   <caption>为什么不用 M04 的其它门面</caption>
 *   <tr><th>门面</th><th>M09 用不用</th><th>为什么</th></tr>
 *   <tr><td>{@code DictionaryFacade}</td><td>✅ 用</td>
 *       <td>{@code TestCase.priority} 是 M04 {@code PRIORITY} 字典的 item code
 *           （{@code 00-scope.md} §3 第 8 项，<strong>不新增字典</strong>）。
 *           存储只存 code，<strong>显示才需要 label</strong></td></tr>
 *   <tr><td>{@code CustomFieldFacade} / {@code CustomFieldWriteFacade}</td>
 *       <td>🔴 <strong>不用</strong></td>
 *       <td>{@code 00-scope.md} §3 的业务清单里<strong>没有自定义字段</strong>。
 *           引入它会让「用例有自定义字段」变成一个<strong>看起来成立</strong>的假设</td></tr>
 *   <tr><td>{@code SystemConfigFacade}</td>
 *       <td>✅ 用（在 {@link TestCaseSettings} 里）</td>
 *       <td>本模块的配置项（{@code nexora.testcase.*}）</td></tr>
 *   <tr><td>{@code FeatureFlagFacade}</td><td>🔴 不用</td>
 *       <td>M09 没有开关控制的业务分支</td></tr>
 *   <tr><td>{@code MenuCatalogFacade}</td><td>🔴 不用</td>
 *       <td>菜单注册在 M03 的权限目录里，不是本模块的事</td></tr>
 * </table>
 *
 * <p><strong>降级方向</strong>：字典不可用时 {@code priority} 的标签解析为空，
 * 界面显示原始 item code（如 {@code P1}）——这<strong>是可接受的降级</strong>，
 * 因为 item code 本身有信息量。而<strong>写路径不校验字典</strong>：
 * 那会让「系统模块挂了」升级为「谁都不能建用例」。
 *
 * <p>⚠️ <strong>写路径不校验 {@code priority} 的合法性</strong>，如实登记这一取舍：
 * {@code 04-api-contract.md} §4.1 的 {@code priority} 是可选字段，
 * 而 M04 的字典是<strong>可配置的</strong>（租户可以加自己的优先级项）。
 * 若在写入时校验「必须存在于字典中」，那么「先删字典项、后改用例」会变成
 * 一串无法保存的用例。M08 的 {@code TaskPriority} 用的是**编译期枚举**
 * （它的优先级是固定的），而 <strong>M09 的优先级是字典驱动的</strong>——
 * 两者的校验强度不同，这是刻意的。
 */
@Component("testCaseSystemFacadeAdapter")
public class SystemFacadeAdapter {

    private static final Logger log = LoggerFactory.getLogger(SystemFacadeAdapter.class);

    /** 降级来源标识。 */
    private static final String DEPENDENCY = "system";

    /** 降级影响标识：依赖整体不可用。 */
    private static final String IMPACT_UNAVAILABLE = "DEPENDENCY_UNAVAILABLE";

    /**
     * 降级影响标识：本次读取优先级标签失败（运行期）。
     *
     * <p>本模块只解析优先级标签（无自定义字段读取），但标签与「依赖整体不可用」
     * 必须用<strong>不同的</strong> impact：降级收集按 {@code dependency + impact} 去重，
     * 共用同一个会让两类失败互相吞并，最终留下哪条取决于调用顺序。
     */
    private static final String IMPACT_PRIORITY_LABEL_FAILED = "PRIORITY_LABEL_READ_FAILED";

    /** 优先级字典的类型码（M04 的既有字典，**M09 不新增**）。 */
    public static final String DICTIONARY_PRIORITY = "PRIORITY";

    private final ObjectProvider<DictionaryFacade> dictionaryFacadeProvider;

    /**
     * 构造适配器。
     *
     * @param dictionaryFacadeProvider M04 字典门面（可选依赖）
     */
    public SystemFacadeAdapter(ObjectProvider<DictionaryFacade> dictionaryFacadeProvider) {
        this.dictionaryFacadeProvider = dictionaryFacadeProvider;
    }

    /**
     * 系统模块不可用造成的降级记录（可用时为空列表）。
     *
     * @return 降级记录；系统模块可用时为空列表
     */
    public List<Degradation> degradations() {
        List<Degradation> declared = available()
                ? List.of()
                : List.of(Degradation.of(
                        DEPENDENCY,
                        IMPACT_UNAVAILABLE,
                        "系统模块当前不可用，优先级的中文标签暂时无法解析（将显示原始编码）"));
        // 合并运行期调用失败：门面在但本次读抛了数据访问异常时，标签降级为空，
        // 只按 Bean 判断会让前端收到「没有标签」却没有提示。
        return DegradationCollector.merge(DEPENDENCY, declared);
    }

    /**
     * 字典门面是否可用。
     *
     * @return 可用返回 {@code true}
     */
    public boolean available() {
        return dictionaryFacadeProvider.getIfAvailable() != null;
    }

    /**
     * 解析优先级的显示标签。
     *
     * @param tenantId 租户标识
     * @param itemCode 优先级 item code，可为 {@code null}
     * @return 标签；不可用、入参为空或字典里没有该 code 时为空
     */
    public Optional<String> priorityLabel(long tenantId, String itemCode) {
        if (itemCode == null || itemCode.isBlank()) {
            return Optional.empty();
        }
        DictionaryFacade facade = dictionaryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("字典门面不可用，优先级 {} 的标签无法解析（租户 {}）", itemCode, tenantId);
            return Optional.empty();
        }
        try {
            return facade.labelOf(tenantId, DICTIONARY_PRIORITY, itemCode);
        } catch (DataAccessException failure) {
            // 读路径降级：标签解析不出来时显示原始 code，而不是让列表/详情 500。
            // 契约 §2.2：依赖不可用的写操作才必须 503；读允许降级。
            log.warn("解析优先级标签失败，降级为无标签（租户 {}，{}）", tenantId, itemCode, failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_PRIORITY_LABEL_FAILED,
                    "系统模块本次读取优先级标签失败，已降级为显示原始编码"));
            return Optional.empty();
        }
    }

    /**
     * 批量解析「优先级 item code → 标签」（列表页用，避免 N+1）。
     *
     * <p>一次 {@code items} 调用之后按 code 建索引，
     * 而不是对每一行各调一次 {@code labelOf}。
     *
     * @param tenantId 租户标识
     * @return item code → 标签；不可用时为空映射
     */
    public Map<String, String> priorityLabels(long tenantId) {
        DictionaryFacade facade = dictionaryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("字典门面不可用，优先级标签无法解析（租户 {}）", tenantId);
            return Map.of();
        }
        Map<String, String> labels = new LinkedHashMap<>();
        try {
            for (DictionaryItemSnapshot item : facade.items(tenantId, DICTIONARY_PRIORITY)) {
                if (item != null && item.enabled()) {
                    labels.put(item.code(), item.label());
                }
            }
        } catch (DataAccessException failure) {
            // 批量标签只是展示增强：拿不到就整批不显示，不能因此让列表接口失败。
            log.warn("批量解析优先级标签失败，降级为空映射（租户 {}）", tenantId, failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_PRIORITY_LABEL_FAILED,
                    "系统模块本次读取优先级标签失败，已降级为显示原始编码"));
            return Map.of();
        }
        return labels;
    }
}
