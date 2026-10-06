package com.nexora.testcase.application.command;

import java.util.Set;

/**
 * 更新测试项目的命令（对应 {@code PATCH /api/v1/test-projects/{id}}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.3。{@code PATCH} 语义：
 * <strong>只有 {@code presentFields} 里列出的字段会被修改</strong>。
 *
 * <p><strong>「不传」与「传 null」的区别</strong>由 {@code presentFields} 表达：
 * 字段不在集合里 = 不修改；在集合里且值为 {@code null} = 清空（描述可清空）。
 *
 * @param presentFields 被提供的字段名集合（{@code FIELD_NAME} / {@code FIELD_DESCRIPTION}）
 * @param name          新名称，可为 {@code null}
 * @param description   新描述，可为 {@code null}（在集合里且为 {@code null} 表示清空）
 * @param version       乐观锁版本（必填）
 */
public record UpdateTestProjectCommand(
        Set<String> presentFields,
        String name,
        String description,
        Long version) {

    /** 字段名：名称。 */
    public static final String FIELD_NAME = "name";

    /** 字段名：描述。 */
    public static final String FIELD_DESCRIPTION = "description";
}
