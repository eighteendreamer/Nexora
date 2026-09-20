package com.nexora.project.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;
import java.util.Map;

/**
 * 整体替换项目级自定义字段取值请求。
 *
 * <p>对应 {@code 04-api-contract.md} §7.2。
 *
 * <p><strong>语义是「整体替换」而不是「增量」</strong>：未出现在 {@code values} 里的
 * 字段被清空，传 {@code null} 表示清空该字段。与 M04 的
 * {@code PUT /custom-field-values} 保持一致——增量语义需要「删除」与「未提供」
 * 两个不同的信号，而 JSON 只能表达 {@code null}。
 *
 * <p><strong>键是字段标识的字符串形式</strong>（如 {@code "12"}）：JSON 对象键只能是
 * 字符串，而字段标识在库里是数字。控制器负责转成 {@code Map<Long, String>}，
 * 并在键不是数字时返回 400——静默丢弃非法键会让「我填了但没保存上」无从解释。
 *
 * @param values 字段标识 → 取值（{@code null} 表示清空），不可为空
 */
public record ReplaceProjectCustomFieldValuesRequest(
        @NotNull(message = "必须提供 values") Map<String, String> values) {
}
