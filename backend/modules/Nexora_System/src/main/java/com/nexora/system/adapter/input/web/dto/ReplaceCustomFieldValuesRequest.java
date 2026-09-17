package com.nexora.system.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * 替换自定义字段取值请求。
 *
 * <p>对应 {@code 04-api-contract.md} §7 的 {@code PUT /custom-field-values}。
 *
 * <p><strong>整体替换而不是逐条 upsert</strong>：业务对象编辑页提交的是完整表单，
 * 逐条 upsert 无法表达「把某个字段清空」——清空与「这次没提交」在增量语义下无法区分，
 * 久而久之会留下一堆本该被清掉的旧值。因此 {@code values} 传 {@code null} 或空
 * 表示<strong>清空全部取值</strong>。
 *
 * <p>{@code values} 的键是字段标识，JSON 对象键为字符串，由 Jackson 直接映射为
 * {@code Long}；非数值键会在请求体反序列化阶段被拒。
 *
 * @param entityType 业务对象类型
 * @param entityId   业务对象标识
 * @param values     字段标识 → 取值；{@code null} 或空表示清空全部取值
 */
public record ReplaceCustomFieldValuesRequest(
        @NotBlank(message = "业务对象类型不能为空")
        @Size(max = 64, message = "业务对象类型不能超过 64 个字符")
        String entityType,
        @NotNull(message = "业务对象标识不能为空") Long entityId,
        Map<Long, String> values) {
}
