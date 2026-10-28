package com.nexora.requirement.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.system.api.CustomFieldDefinitionSnapshot;
import com.nexora.system.api.CustomFieldFacade;
import com.nexora.system.api.CustomFieldWriteFacade;
import com.nexora.system.api.DictionaryFacade;
import com.nexora.system.api.DictionaryItemSnapshot;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/**
 * M04 系统门面的适配器：字典、自定义字段定义与取值。
 *
 * <p>对应 {@code 01-module-design.md} §4.6.3 与 {@code 04-api-contract.md} §1.7.2。
 * 三个门面<strong>分开判定可用性</strong>：字典与自定义字段是两件独立的事，
 * 用「系统模块是否可用」一把尺子会让「只有自定义字段门面缺失」被报成
 * 「字典也不可用」，从而把一次 400（优先级不在字典）掩盖成 503。
 *
 * <table border="1">
 *   <caption>三个门面与各自的降级方向</caption>
 *   <tr><th>门面</th><th>写路径不可用</th><th>读路径不可用</th></tr>
 *   <tr><td>{@code DictionaryFacade}</td>
 *       <td>503 {@code REQUIREMENT_DICTIONARY_UNAVAILABLE}</td>
 *       <td>优先级标签为 {@code null} + {@code degradations}</td></tr>
 *   <tr><td>{@code CustomFieldFacade}</td>
 *       <td>503 {@code REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE}</td>
 *       <td>定义与取值都为空 + {@code degradations}（前端不渲染该区域）</td></tr>
 *   <tr><td>{@code CustomFieldWriteFacade}</td>
 *       <td>503 {@code REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE}（<strong>不静默丢弃</strong>）</td>
 *       <td>不涉及</td></tr>
 * </table>
 *
 * <p><strong>写入门面缺失时直接失败而不是静默跳过</strong>：跳过会让
 * 「用户以为填进去了」与「库里没有」同时成立，且无迹可查（与 M06 同一取舍）。
 */
@Component("requirementSystemFacadeAdapter")
public class SystemFacadeAdapter {

    private static final Logger log = LoggerFactory.getLogger(SystemFacadeAdapter.class);

    /** 降级来源标识。 */
    private static final String DEPENDENCY = "system";

    /** 降级影响标识：依赖整体不可用（装配期：门面 Bean 缺失）。 */
    private static final String IMPACT_UNAVAILABLE = "DEPENDENCY_UNAVAILABLE";

    /**
     * 降级影响标识：本次读取优先级标签失败（运行期）。
     *
     * <p>与 {@link #IMPACT_CUSTOM_FIELD_READ_FAILED} 分开：降级收集按
     * {@code dependency + impact} 去重，若共用同一个 impact，
     * 「标签读不到」与「字段读不到」会互相吞并，提示内容取决于调用顺序。
     */
    private static final String IMPACT_PRIORITY_LABEL_FAILED = "PRIORITY_LABEL_READ_FAILED";

    /** 降级影响标识：本次读取自定义字段失败（运行期）。 */
    private static final String IMPACT_CUSTOM_FIELD_READ_FAILED = "CUSTOM_FIELD_READ_FAILED";

    private final ObjectProvider<DictionaryFacade> dictionaryFacadeProvider;
    private final ObjectProvider<CustomFieldFacade> customFieldFacadeProvider;
    private final ObjectProvider<CustomFieldWriteFacade> customFieldWriteFacadeProvider;

    /**
     * 构造适配器。
     *
     * @param dictionaryFacadeProvider         M04 字典门面（可选依赖）
     * @param customFieldFacadeProvider        M04 自定义字段读取门面（可选依赖）
     * @param customFieldWriteFacadeProvider   M04 自定义字段写入门面（可选依赖）
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public SystemFacadeAdapter(
            ObjectProvider<DictionaryFacade> dictionaryFacadeProvider,
            ObjectProvider<CustomFieldFacade> customFieldFacadeProvider,
            ObjectProvider<CustomFieldWriteFacade> customFieldWriteFacadeProvider) {
        this.dictionaryFacadeProvider = dictionaryFacadeProvider;
        this.customFieldFacadeProvider = customFieldFacadeProvider;
        this.customFieldWriteFacadeProvider = customFieldWriteFacadeProvider;
    }

    /**
     * 系统模块不可用造成的降级记录（可用时为空列表）。
     *
     * <p>判定依据是<strong>字典门面与自定义字段读取门面</strong>是否可用：
     * 只有它们参与读响应的拼装。写入门面的缺失在写路径上直接失败，
     * 不产生读降级记录。
     *
     * @return 降级记录；两个读门面都可用时为空列表
     */
    public List<Degradation> degradations() {
        List<Degradation> declared = dictionaryAvailable() && customFieldAvailable()
                ? List.of()
                : List.of(Degradation.of(
                        DEPENDENCY,
                        IMPACT_UNAVAILABLE,
                        "系统模块当前不可用，优先级标签与自定义字段暂时无法解析"));
        // 合并「运行期调用失败」的收集结果：门面可用但某次调用抛了数据访问异常时，
        // 读路径会降级为空，若只按 Bean 是否存在判断，前端收到的是「空」而没有提示。
        return DegradationCollector.merge(DEPENDENCY, declared);
    }

    /**
     * 字典门面是否可用。
     *
     * @return 可用返回 {@code true}
     */
    public boolean dictionaryAvailable() {
        return dictionaryFacadeProvider.getIfAvailable() != null;
    }

    /**
     * 自定义字段读取门面是否可用。
     *
     * @return 可用返回 {@code true}
     */
    public boolean customFieldAvailable() {
        return customFieldFacadeProvider.getIfAvailable() != null;
    }

    /**
     * 断言字典门面可用（优先级写入的前置）。
     *
     * @throws NexoraException 字典服务不可用（503）
     */
    public void requireDictionaryAvailable() {
        if (!dictionaryAvailable()) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_DICTIONARY_UNAVAILABLE,
                    "字典服务不可用，无法校验优先级，已拒绝该写操作");
        }
    }

    /**
     * 断言自定义字段门面可用（自定义字段写入的前置）。
     *
     * @throws NexoraException 自定义字段服务不可用（503）
     */
    public void requireCustomFieldAvailable() {
        if (!customFieldAvailable()) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE,
                    "自定义字段服务不可用，无法校验或读取自定义字段");
        }
    }

    /**
     * 读优先级字典项（写路径校验用）。
     *
     * <p>调用方应<strong>先</strong>调 {@link #requireDictionaryAvailable()}——
     * 否则「门面 Bean 缺失」会被读成「字典里没有任何优先级」，从而把 503 变成
     * 一个 400「优先级不在字典中」，把用户引向错误的修复方向。
     *
     * <p><strong>两种「拿不到」的方向不同</strong>：
     * <ul>
     *   <li>门面 Bean 缺失 → 返回空列表（由前置的 {@code require*} 负责拒绝）；</li>
     *   <li>门面调用抛 {@link DataAccessException} → 抛 503，不降级——
     *       那才是契约里的「调用失败」。</li>
     * </ul>
     *
     * @param tenantId 租户标识
     * @param typeCode 字典类型编码
     * @return 字典项列表；仅门面 Bean 缺失时为空列表
     * @throws NexoraException 门面调用失败（503）
     */
    public List<DictionaryItemSnapshot> dictionaryItems(long tenantId, String typeCode) {
        DictionaryFacade facade = dictionaryFacadeProvider.getIfAvailable();
        if (facade == null) {
            return List.of();
        }
        try {
            return facade.items(tenantId, typeCode);
        } catch (DataAccessException failure) {
            // 契约 04 §1.7.2 / §2.2：M04「调用失败」→ 503，不能让它退化成 500。
            //
            // ⚠️ 只有「抛出」才算调用失败。门面约定「字典类型不存在返回空列表」，
            // 那种情况是「这个租户没配」，必须继续走 400 非法优先级；
            // 若在这里把空列表也翻译成 503，用户会被告知「服务不可用」，而实际是值填错了。
            //
            // ⚠️ 只捕 DataAccessException（库/连接失败这一类）：M04 自己的缓存层已经把
            // Redis 故障降级为「直读数据库」，因此这里剩下会抛的就是数据访问层。
            // 业务异常（400/409）与编程错误照常上抛——项目禁 catch RuntimeException
            // （checkstyle IllegalCatch），且把「值填错了」包成 503 会误导用户。
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_DICTIONARY_UNAVAILABLE,
                    "读取字典 " + typeCode + " 失败（租户 " + tenantId + "），无法校验优先级，已拒绝该写操作",
                    failure);
        }
    }

    /**
     * 翻译优先级标签（读路径用）。
     *
     * @param tenantId 租户标识
     * @param typeCode 字典类型编码
     * @param itemCode 字典项编码，可为 {@code null}
     * @return 标签；不可用、入参为空或查不到时为空
     */
    public Optional<String> dictionaryLabel(long tenantId, String typeCode, String itemCode) {
        if (itemCode == null || itemCode.isBlank()) {
            return Optional.empty();
        }
        DictionaryFacade facade = dictionaryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("字典服务不可用，{} 的标签无法解析（租户 {}）", itemCode, tenantId);
            return Optional.empty();
        }
        try {
            return facade.labelOf(tenantId, typeCode, itemCode);
        } catch (DataAccessException failure) {
            // 读路径降级：标签解析不出来时返回空，而不是让整个详情接口 500（04 §1.7.1）。
            // 通过请求级收集上报：degradations() 会 merge 它，前端据此提示
            // 「优先级标签暂时无法解析」，而不是只看到一个空的标签。
            log.warn("解析字典标签失败，降级为无标签（租户 {}，{}）", tenantId, itemCode, failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_PRIORITY_LABEL_FAILED,
                    "系统模块本次读取优先级标签失败，已降级为显示原始编码"));
            return Optional.empty();
        }
    }

    /**
     * 读自定义字段定义（读路径用）。
     *
     * @param tenantId   租户标识
     * @param entityType 实体类型（{@code requirement}）
     * @return 定义列表；不可用时为空列表
     */
    public List<CustomFieldDefinitionSnapshot> customFieldDefinitions(
            long tenantId, String entityType) {
        CustomFieldFacade facade = customFieldFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("自定义字段服务不可用，{} 的字段定义无法读取（租户 {}）", entityType, tenantId);
            return List.of();
        }
        try {
            return facade.definitions(tenantId, entityType);
        } catch (DataAccessException failure) {
            // 读路径按契约降级（04 §1.7.1）：拿不到定义就当作「没有字段」，
            // 让详情页照常返回其余内容，而不是整页 500。
            // 同样通过请求级收集上报（与标签失败用不同 impact，避免被去重吞并）。
            // ⚠️ 写路径不得复用本方法——降级成空列表会让校验器把「依赖挂了」
            // 报成「字段不存在」（400），把用户引向错误的修复方向。
            // 写路径用 {@code requireCustomFieldDefinitions}。
            log.warn("读取自定义字段定义失败，按降级返回空列表（租户 {}，类型 {}）",
                    tenantId, entityType, failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_CUSTOM_FIELD_READ_FAILED,
                    "系统模块本次读取自定义字段失败，字段区域暂时为空"));
            return List.of();
        }
    }

    /**
     * 读自定义字段定义（<strong>写路径用</strong>，失败即拒绝）。
     *
     * <p>与 {@link #customFieldDefinitions} 的区别只有一处，但这一处很关键：
     * 写路径拿不到定义时<strong>必须返回 503</strong>，不能降级成空列表——
     * 那会让「依赖不可用」被翻译成「你填的字段不存在」（400），
     * 用户会去改一个本来正确的输入。
     *
     * @param tenantId   租户标识
     * @param entityType 实体类型（{@code requirement}）
     * @return 定义列表（门面正常返回，可能是空列表：表示本租户没配字段）
     * @throws NexoraException 门面缺失（503）或数据访问异常（503）
     */
    public List<CustomFieldDefinitionSnapshot> requireCustomFieldDefinitions(
            long tenantId, String entityType) {
        CustomFieldFacade facade = customFieldFacadeProvider.getIfAvailable();
        if (facade == null) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE,
                    "自定义字段服务不可用，无法校验自定义字段，已拒绝该写操作");
        }
        try {
            return facade.definitions(tenantId, entityType);
        } catch (DataAccessException failure) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE,
                    "读取自定义字段定义失败（租户 " + tenantId + "，类型 " + entityType
                            + "），无法校验，已拒绝该写操作",
                    failure);
        }
    }

    /**
     * 读自定义字段取值（读路径用）。
     *
     * @param tenantId   租户标识
     * @param entityType 实体类型（{@code requirement}）
     * @param entityId   实体标识
     * @return 字段标识 → 取值；不可用时为空映射
     */
    public Map<Long, String> customFieldValues(long tenantId, String entityType, long entityId) {
        CustomFieldFacade facade = customFieldFacadeProvider.getIfAvailable();
        if (facade == null) {
            return Map.of();
        }
        try {
            return facade.values(tenantId, entityType, entityId);
        } catch (DataAccessException failure) {
            // 读路径取值的调用方只有详情/单独拉取，按契约降级为空映射。
            log.warn("读取自定义字段取值失败，按降级返回空映射（租户 {}，{}#{}）",
                    tenantId, entityType, entityId, failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_CUSTOM_FIELD_READ_FAILED,
                    "系统模块本次读取自定义字段失败，字段区域暂时为空"));
            return Map.of();
        }
    }

    /**
     * 整体替换自定义字段取值（写路径）。
     *
     * <p><strong>本方法不吞异常</strong>：调用方在事务里，写入失败必须让整个事务回滚。
     *
     * @param tenantId   租户标识
     * @param entityType 实体类型（{@code requirement}）
     * @param entityId   实体标识
     * @param values     字段标识 → 取值；{@code null} 或空表示清空全部取值
     * @throws NexoraException 写入门面缺失（503）或取值被 M04 拒绝
     */
    public void replaceCustomFieldValues(
            long tenantId, String entityType, long entityId, Map<Long, String> values) {
        CustomFieldWriteFacade facade = customFieldWriteFacadeProvider.getIfAvailable();
        if (facade == null) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE,
                    "系统自定义字段模块尚未提供取值写入门面（CustomFieldWriteFacade），"
                            + "需求级自定义字段取值暂时无法写入；本次请求已拒绝，未做任何改动");
        }
        try {
            facade.replaceValues(tenantId, entityType, entityId, values);
        } catch (DataAccessException failure) {
            // 只捕 DataAccessException：M04 对取值格式/必填校验抛的是自己的
            // NexoraException（400 类），那是用户可修正的错误，必须原样上抛——
            // 包成 503 会把「值填错了」说成「服务挂了」。
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE,
                    "写入自定义字段取值失败（租户 " + tenantId + "，" + entityType + "#" + entityId
                            + "），本次写入已回滚",
                    failure);
        }
    }
}
