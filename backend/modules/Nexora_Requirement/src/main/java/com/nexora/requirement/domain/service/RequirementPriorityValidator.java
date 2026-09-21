package com.nexora.requirement.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;
import com.nexora.requirement.domain.model.RequirementPriority;
import com.nexora.system.api.DictionaryItemSnapshot;
import java.util.List;

/**
 * 优先级的合法性校验（<strong>只在写入路径调用</strong>）。
 *
 * <p><strong>为什么不在 {@link RequirementPriority} 值对象里校验</strong>（决策 D41）：
 * 值对象在反序列化（从库里读）时也会被构造。若它查字典，那么「租户删掉了『紧急』
 * 这个字典项」之后，<strong>所有历史需求的读取都会失败</strong>。
 * 校验必须只在写入路径发生。
 *
 * <p><strong>本类不持有 M04 的 Facade</strong>（与 M06 的
 * {@code ProjectCustomFieldValidator} 同一纪律）：字典项由调用方取好后传入。
 *
 * <table border="1">
 *   <caption>为什么不注入 Facade</caption>
 *   <tr><th>理由</th><th>说明</th></tr>
 *   <tr><td>领域层必须无 IO，可纯单测</td>
 *       <td>传一个 {@code List<DictionaryItemSnapshot>} 就能测，不需要 mock Spring bean</td></tr>
 *   <tr><td>「M04 不可用时怎么办」是<strong>应用层</strong>的事</td>
 *       <td>{@code 01-module-design.md} §4.5.4：写需求时 M04 不可用 →
 *           拒绝（{@code REQUIREMENT_DICTIONARY_UNAVAILABLE}，503）；
 *           读需求时降级（优先级显示原始 code + {@code degradations}）。
 *           降级策略留在适配器里，领域层不必知道「依赖缺席」这件事</td></tr>
 * </table>
 *
 * <p><strong>M04 不可用时的行为</strong>：
 *
 * <table border="1">
 *   <caption>降级</caption>
 *   <tr><th>场景</th><th>行为</th></tr>
 *   <tr><td>写需求时 M04 不可用</td>
 *       <td><strong>拒绝</strong>（{@code REQUIREMENT_DICTIONARY_UNAVAILABLE}，503）
 *           ——不能假装写成功</td></tr>
 *   <tr><td>读需求时 M04 不可用</td>
 *       <td><strong>降级</strong>：优先级显示原始 code（不翻译成中文），并带 {@code degradations}</td></tr>
 * </table>
 */
public class RequirementPriorityValidator {

    /** 优先级所在的字典类型编码（M04 的内置字典，M07 不新增，{@code 03-database-design.md} §8）。 */
    public static final String DICTIONARY_TYPE = "PRIORITY";

    /**
     * 校验优先级取值在字典内（优先级为 {@code null} 时放行——它是可空字段）。
     *
     * @param priority      优先级，可为 {@code null}
     * @param priorityItems 该租户 {@code PRIORITY} 字典的项（M04 权威给出），可为 {@code null}
     * @throws NexoraException 优先级不在字典内
     */
    public void requireValid(RequirementPriority priority, List<DictionaryItemSnapshot> priorityItems) {
        if (priority == null) {
            return;
        }
        List<DictionaryItemSnapshot> items = priorityItems == null ? List.of() : priorityItems;
        boolean exists = items.stream()
                .anyMatch(item -> item != null && priority.code().equals(item.code()));
        if (!exists) {
            throw new NexoraException(
                    RequirementErrorCode.REQUIREMENT_PRIORITY_INVALID,
                    "优先级 " + priority.code() + " 不在字典 " + DICTIONARY_TYPE + " 中");
        }
    }
}
