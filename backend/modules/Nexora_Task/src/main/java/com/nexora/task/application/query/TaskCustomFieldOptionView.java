package com.nexora.task.application.query;

/**
 * 自定义字段选项读模型（{@code TaskCustomFieldView.options} 的元素）。
 *
 * <p>对应 {@code 04-api-contract.md} §10.2 的
 * {@code { "code": "P1", "label": "P1" }}。
 *
 * @param code  选项编码
 * @param label 选项标签
 */
public record TaskCustomFieldOptionView(String code, String label) {
}
