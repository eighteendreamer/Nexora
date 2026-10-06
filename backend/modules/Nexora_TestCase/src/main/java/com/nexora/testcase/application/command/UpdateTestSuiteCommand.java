package com.nexora.testcase.application.command;

import java.util.Set;

/**
 * 更新测试套件的命令（对应 {@code PATCH /api/v1/test-suites/{id}}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.4。{@code PATCH} 语义。
 *
 * <p><strong>没有 {@code parentId}</strong>：移动套件是独立端点
 * （{@code POST /test-suites/{id}/move}）——它是<strong>高危</strong>且需要二次确认，
 * 把它藏进 {@code PATCH} 会让「高危」这个属性丢失。
 *
 * @param presentFields 被提供的字段名集合（{@code FIELD_NAME} / {@code FIELD_SORT_ORDER}）
 * @param name          新名称，可为 {@code null}
 * @param sortOrder     新排序值，可为 {@code null}
 * @param version       乐观锁版本（必填）
 */
public record UpdateTestSuiteCommand(
        Set<String> presentFields,
        String name,
        Integer sortOrder,
        Long version) {

    /** 字段名：名称。 */
    public static final String FIELD_NAME = "name";

    /** 字段名：排序值。 */
    public static final String FIELD_SORT_ORDER = "sortOrder";
}
