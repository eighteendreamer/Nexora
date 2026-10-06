package com.nexora.testcase.application.command;

import java.util.List;

/**
 * 替换用例标签的命令（对应 {@code PUT /api/v1/test-cases/{id}/tags}）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.2。<strong>整体替换</strong>：
 * 提交完整的 {@code labelIds} 列表。
 *
 * <p><strong>写时校验</strong>：每个 {@code labelId} 必须<strong>属于用例的项目</strong>
 * （经 M06 的 {@code ProjectQueryFacade.labelsOf}）——
 * 标签是<strong>项目内私有</strong>的，不校验会让「A 项目的标签」挂到
 * 「B 项目的用例」上，而界面上那是一个<strong>能显示、能点、但语义无意义</strong>的标签，
 * 且不会报错。
 *
 * <p><strong>只存 {@code labelId}，不存 {@code code}</strong>（§9.3）：
 * {@code code} 会变，存 {@code code} 会在改 code 之后产生<strong>静默的悬空引用</strong>。
 *
 * @param labelIds 新的标签标识列表（可为空 = 清空；上限 20）
 * @param version  乐观锁版本（必填）
 */
public record ReplaceTagsCommand(
        List<Long> labelIds,
        Long version) {
}
