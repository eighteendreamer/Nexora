package com.nexora.requirement.application.query;

/**
 * 自定义字段定义读模型（需求详情与 §8.1 共用的形状）。
 *
 * <p>字段名与 {@code 04-api-contract.md} §3.3 / §8.1 的示例逐字对应：
 * {@code id} / {@code code} / {@code name} / {@code type} / {@code required}。
 *
 * <p><strong>为什么不直接返回 M04 的 {@code CustomFieldDefinitionSnapshot}</strong>：
 * 它是跨模块契约（含 {@code options} / {@code validation} / {@code defaultValue}
 * 等内部细节），把它直接放进 HTTP 响应会让 M04 的契约变更直接成为 M07 的接口变更。
 *
 * @param id       字段标识
 * @param code     字段编码
 * @param name     字段名（M04 的 {@code label}）
 * @param type     字段类型（小写外部名，如 {@code string} / {@code date}）
 * @param required 是否必填
 */
public record RequirementCustomFieldDefinitionView(
        long id,
        String code,
        String name,
        String type,
        boolean required) {
}
