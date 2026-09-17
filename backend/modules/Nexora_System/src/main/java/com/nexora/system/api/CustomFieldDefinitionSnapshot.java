package com.nexora.system.api;

/**
 * 自定义字段定义只读快照。
 *
 * <p>{@code options} 与 {@code validation} 保持领域里的 JSON 文本形态，不解析成结构：
 * 本模块只负责存储与透传，解释规则是使用方业务模块的事。若在这里解析，
 * 就得为「字段类型不同、规则形状不同」维护一套结构，而它并不产生任何价值。
 *
 * <p><strong>取值语义不由本模块校验</strong>：{@code user} / {@code department}
 * 类型的值是否是本租户的有效对象，由使用方业务模块负责（{@code 02-domain-model.md} §8.2）。
 *
 * @param id           字段标识
 * @param entityType   挂载的业务对象类型
 * @param code         字段编码
 * @param label        展示名
 * @param fieldType    字段类型（小写外部名，如 {@code decimal}）
 * @param required     是否必填
 * @param defaultValue 默认值，可为 {@code null}
 * @param options      选项 JSON 文本，可为 {@code null}
 * @param validation   校验规则 JSON 文本，可为 {@code null}
 * @param sortOrder    排序
 * @param enabled      是否启用
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record CustomFieldDefinitionSnapshot(
        Long id,
        String entityType,
        String code,
        String label,
        String fieldType,
        boolean required,
        String defaultValue,
        String options,
        String validation,
        int sortOrder,
        boolean enabled) {
}
