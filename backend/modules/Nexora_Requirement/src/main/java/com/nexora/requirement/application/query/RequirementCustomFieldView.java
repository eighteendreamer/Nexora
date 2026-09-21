package com.nexora.requirement.application.query;

import java.util.List;
import java.util.Map;

/**
 * 需求自定义字段读模型（定义 + 取值一起返回）。
 *
 * <p>对应 {@code 04-api-contract.md} §8.1。它与详情里的
 * {@code customFields} / {@code customFieldDefinitions} <strong>形状一致</strong>
 * （§8.1 明确要求「两者返回的数据形状必须一致（同一处实现）」），
 * 因此两个接口共用 {@code RequirementCustomFieldService#list} 这一个实现。
 *
 * <p><strong>为什么值与定义不内联成一个对象</strong>（§3.3.1）：
 * 写入时需要的是 {@code {定义id: 值}} 的形状（{@code CustomFieldWriteFacade.replaceValues}
 * 的签名如此）。GET 返回数组会让前端多做一次转换，而转换可能出错（例如漏掉空值字段）。
 * 两个字段分开返回，<strong>GET 与 PUT 的形状对称</strong>。
 *
 * <p><strong>M04 不可用时两者都为空</strong> + {@code degradations}
 * （前端不渲染自定义字段区）。
 *
 * @param definitions 字段定义（按排序序号）
 * @param values      字段标识（字符串形式）→ 取值
 */
public record RequirementCustomFieldView(
        List<RequirementCustomFieldDefinitionView> definitions,
        Map<String, String> values) {

    /**
     * 构造读模型并归一。
     */
    public RequirementCustomFieldView {
        definitions = definitions == null ? List.of() : List.copyOf(definitions);
        values = values == null ? Map.of() : Map.copyOf(values);
    }

    /**
     * 空结果（依赖不可用时使用）。
     *
     * @return 空读模型
     */
    public static RequirementCustomFieldView empty() {
        return new RequirementCustomFieldView(List.of(), Map.of());
    }
}
