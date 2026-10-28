package com.nexora.task.infrastructure;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.response.Degradation;
import com.nexora.core.common.response.DegradationCollector;
import com.nexora.system.api.CustomFieldDefinitionSnapshot;
import com.nexora.system.api.CustomFieldFacade;
import com.nexora.system.api.CustomFieldWriteFacade;
import com.nexora.system.api.DictionaryFacade;
import com.nexora.system.api.DictionaryItemSnapshot;
import com.nexora.task.api.TaskApiErrorCode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/**
 * M04 系统门面的适配器：优先级字典、自定义字段定义与取值。
 *
 * <p>对应 {@code 04-api-contract.md} §1.7 的降级清单第 6 条与 §10.2。
 * 三个门面<strong>分开判定可用性</strong>：字典与自定义字段是两件独立的事，
 * 用「系统模块是否可用」一把尺子会让「只有自定义字段门面缺失」被报成
 * 「字典也不可用」，从而把一次 400（优先级不在字典）掩盖成 503。
 *
 * <table border="1">
 *   <caption>三个门面与各自的降级方向</caption>
 *   <tr><th>门面</th><th>写路径不可用</th><th>读路径不可用</th></tr>
 *   <tr><td>{@code DictionaryFacade}</td>
 *       <td>503 {@code TASK_API_DEPENDENCY_MISSING}</td>
 *       <td>优先级标签为 {@code null} + {@code degradations}</td></tr>
 *   <tr><td>{@code CustomFieldFacade}</td>
 *       <td>503 {@code TASK_API_DEPENDENCY_MISSING}</td>
 *       <td>定义与取值都为空 + {@code degradations}（前端不渲染该区域）</td></tr>
 *   <tr><td>{@code CustomFieldWriteFacade}</td>
 *       <td>503 {@code TASK_API_DEPENDENCY_MISSING}（<strong>不静默丢弃</strong>）</td>
 *       <td>不涉及</td></tr>
 * </table>
 *
 * <p><strong>写入门面缺失时直接失败而不是静默跳过</strong>：跳过会让
 * 「用户以为填进去了」与「库里没有」同时成立，且无迹可查（与 M06 / M07 同一取舍）。
 *
 * <p><strong>{@code entityType} 取值是 {@code "task"}（小写单数模块短名）</strong>：
 * {@code 04-api-contract.md} §10.2 写作 {@code "TASK"}（大写），但核对 M04 的实际约定
 * 与 M07 的实现后确认应为<strong>小写</strong>——M07 的 {@code ModuleConfiguration}
 * 注释逐字写明「{@code ENTITY_TYPE = "requirement"} 是决策 D42 的小写单数模块短名，
 * 与 M04 的字段定义表里的取值必须逐字一致」，且 M04 的迁移注释也写
 * 「挂载的业务对象类型（如 project / server），由业务模块约定」。
 * 因此本模块用 {@code "task"}——若写成 {@code "TASK"}，M04 里为任务定义的字段
 * <strong>永远读不到</strong>，而系统<strong>不报错</strong>，只表现为「自定义字段区块总是空的」。
 * 该常量集中在 {@link #ENTITY_TYPE}，调用方不得自行拼字符串。
 */
@Component("taskSystemFacadeAdapter")
public class SystemFacadeAdapter {

    private static final Logger log = LoggerFactory.getLogger(SystemFacadeAdapter.class);

    /** 降级来源标识。 */
    private static final String DEPENDENCY = "system";

    /** 降级影响标识：依赖整体不可用。 */
    private static final String IMPACT_UNAVAILABLE = "DEPENDENCY_UNAVAILABLE";

    /**
     * 降级影响标识：本次读取优先级标签失败（运行期）。
     *
     * <p>与「自定义字段读取失败」分开：降级收集按 {@code dependency + impact} 去重，
     * 共用同一 impact 会让两类失败互相吞并，提示取决于调用顺序。
     */
    private static final String IMPACT_PRIORITY_LABEL_FAILED = "PRIORITY_LABEL_READ_FAILED";

    /** 降级影响标识：本次读取自定义字段失败（运行期）。 */
    private static final String IMPACT_CUSTOM_FIELD_READ_FAILED = "CUSTOM_FIELD_READ_FAILED";

    /**
     * 自定义字段挂载的实体类型（<strong>小写</strong>，与 M04 的既有取值逐字一致）。
     *
     * <p>见类注释：契约 §10.2 的 {@code "TASK"} 与实际约定不符。
     */
    public static final String ENTITY_TYPE = "task";

    /** 优先级字典的类型编码（M04 的 {@code PRIORITY} 字典）。 */
    public static final String DICTIONARY_TYPE_PRIORITY = "PRIORITY";

    private final ObjectProvider<DictionaryFacade> dictionaryFacadeProvider;
    private final ObjectProvider<CustomFieldFacade> customFieldFacadeProvider;
    private final ObjectProvider<CustomFieldWriteFacade> customFieldWriteFacadeProvider;

    /**
     * 构造适配器。
     *
     * @param dictionaryFacadeProvider        M04 字典门面（可选依赖）
     * @param customFieldFacadeProvider       M04 自定义字段读取门面（可选依赖）
     * @param customFieldWriteFacadeProvider  M04 自定义字段写入门面（可选依赖）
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
        // 合并运行期调用失败：门面在但某次读抛了数据访问异常时，读路径降级为空，
        // 只按 Bean 判断会让前端收到「空」而没有提示。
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
                    TaskApiErrorCode.API_DEPENDENCY_MISSING,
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
                    TaskApiErrorCode.API_DEPENDENCY_MISSING,
                    "自定义字段服务不可用，无法校验或读取自定义字段");
        }
    }

    /**
     * 读优先级字典项（写路径校验用，不可用时返回空列表）。
     *
     * <p>调用方应<strong>先</strong>调 {@link #requireDictionaryAvailable()}——
     * 否则「字典不可用」会被读成「字典里没有任何优先级」，从而把 503 变成
     * 一个 400「优先级不在字典中」，把用户引向错误的修复方向。
     *
     * @param tenantId 租户标识
     * @param typeCode 字典类型编码
     * @return 字典项列表；不可用时为空列表
     */
    public List<DictionaryItemSnapshot> dictionaryItems(long tenantId, String typeCode) {
        DictionaryFacade facade = dictionaryFacadeProvider.getIfAvailable();
        if (facade == null) {
            return List.of();
        }
        try {
            return facade.items(tenantId, typeCode);
        } catch (DataAccessException failure) {
            // 契约 §2.2 / §1.7：依赖模块「调用失败」→ 503（TASK_API_DEPENDENCY_MISSING）。
            // 只有「抛出」才算调用失败；字典类型不存在时门面返回空列表，
            // 那必须继续走 400「优先级不在字典中」，否则会把输入错误说成服务故障。
            throw new NexoraException(
                    TaskApiErrorCode.API_DEPENDENCY_MISSING,
                    "读取字典 " + typeCode + " 失败（租户 " + tenantId + "），无法校验优先级，已拒绝该写操作",
                    failure);
        }
    }

    /**
     * 断言优先级在字典中（写路径的前置）。
     *
     * <p>{@code priority} 为 {@code null} / 空白时<strong>直接放行</strong>：
     * 契约 §3.1 把优先级登记为可选字段。
     *
     * <p>错误码用 Core 的 {@code BAD_REQUEST}：{@code TaskErrorCode}（43 项）与
     * {@code 04-api-contract.md} §2.1 都<strong>没有</strong>「优先级不在字典」的专用码
     * （M07 有自己的 {@code REQUIREMENT_PRIORITY_INVALID}，M08 没有）。
     * 与 {@code TaskPriority} 的格式校验（抛平台 400）保持一致，不新造错误码——
     * 新造一个错误码需要同步契约、前端文案与测试，而契约未登记它。
     *
     * @param tenantId 租户标识
     * @param priority 优先级 code，可为 {@code null}
     * @throws NexoraException 字典不可用（503）／优先级不在字典中（400）
     */
    public void requirePriorityInDictionary(long tenantId, String priority) {
        if (priority == null || priority.isBlank()) {
            return;
        }
        requireDictionaryAvailable();
        boolean exists = dictionaryItems(tenantId, DICTIONARY_TYPE_PRIORITY).stream()
                .anyMatch(item -> priority.equals(item.code()));
        if (!exists) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "优先级 " + priority + " 不在字典 " + DICTIONARY_TYPE_PRIORITY + " 中");
        }
    }

    /**
     * 翻译优先级标签（读路径用）。
     *
     * @param tenantId 租户标识
     * @param itemCode 字典项编码，可为 {@code null}
     * @return 标签；不可用、入参为空或查不到时为空
     */
    public Optional<String> priorityLabel(long tenantId, String itemCode) {
        if (itemCode == null || itemCode.isBlank()) {
            return Optional.empty();
        }
        DictionaryFacade facade = dictionaryFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("字典服务不可用，优先级 {} 的标签无法解析（租户 {}）", itemCode, tenantId);
            return Optional.empty();
        }
        try {
            return facade.labelOf(tenantId, DICTIONARY_TYPE_PRIORITY, itemCode);
        } catch (DataAccessException failure) {
            // 读路径降级：标签解析不出来时显示原始 code，而不是让列表/详情 500。
            log.warn("解析优先级标签失败，降级为无标签（租户 {}，{}）", tenantId, itemCode, failure);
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
     * @param tenantId 租户标识
     * @return 定义列表；不可用时为空列表
     */
    public List<CustomFieldDefinitionSnapshot> customFieldDefinitions(long tenantId) {
        CustomFieldFacade facade = customFieldFacadeProvider.getIfAvailable();
        if (facade == null) {
            log.warn("自定义字段服务不可用，{} 的字段定义无法读取（租户 {}）", ENTITY_TYPE, tenantId);
            return List.of();
        }
        try {
            return facade.definitions(tenantId, ENTITY_TYPE);
        } catch (DataAccessException failure) {
            // 读路径降级：拿不到定义就当作「没有字段」，让详情照常返回其余内容。
            log.warn("读取自定义字段定义失败，按降级返回空列表（租户 {}）", tenantId, failure);
            DegradationCollector.record(Degradation.of(
                    DEPENDENCY,
                    IMPACT_CUSTOM_FIELD_READ_FAILED,
                    "系统模块本次读取自定义字段失败，字段区域暂时为空"));
            return List.of();
        }
    }

    /**
     * 读自定义字段取值（读路径用）。
     *
     * @param tenantId 租户标识
     * @param taskId   任务标识
     * @return 字段标识 → 取值；不可用时为空映射
     */
    public Map<Long, String> customFieldValues(long tenantId, long taskId) {
        CustomFieldFacade facade = customFieldFacadeProvider.getIfAvailable();
        if (facade == null) {
            return Map.of();
        }
        try {
            return facade.values(tenantId, ENTITY_TYPE, taskId);
        } catch (DataAccessException failure) {
            log.warn("读取自定义字段取值失败，按降级返回空映射（租户 {}，任务 {}）", tenantId, taskId, failure);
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
     * @param tenantId 租户标识
     * @param taskId   任务标识
     * @param values   字段标识 → 取值；{@code null} 或空表示清空全部取值
     * @throws NexoraException 写入门面缺失（503）或取值被 M04 拒绝
     */
    public void replaceCustomFieldValues(long tenantId, long taskId, Map<Long, String> values) {
        CustomFieldWriteFacade facade = customFieldWriteFacadeProvider.getIfAvailable();
        if (facade == null) {
            throw new NexoraException(
                    TaskApiErrorCode.API_DEPENDENCY_MISSING,
                    "系统自定义字段模块尚未提供取值写入门面（CustomFieldWriteFacade），"
                            + "任务级自定义字段取值暂时无法写入；本次请求已拒绝，未做任何改动");
        }
        try {
            facade.replaceValues(tenantId, ENTITY_TYPE, taskId, values);
        } catch (DataAccessException failure) {
            // 只捕 DataAccessException：M04 的取值校验异常是可修正的 400，
            // 由调用方翻译成 TASK_CUSTOM_FIELD_INVALID，不能在这里包成 503。
            throw new NexoraException(
                    TaskApiErrorCode.API_DEPENDENCY_MISSING,
                    "写入自定义字段取值失败（租户 " + tenantId + "，任务 " + taskId + "），本次写入已回滚",
                    failure);
        }
    }
}
