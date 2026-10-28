package com.nexora.requirement.application.command;

import java.util.Map;

/**
 * 整体替换需求自定义字段取值的命令。
 *
 * <p>对应 {@code 04-api-contract.md} §8.2。
 *
 * <p><strong>整体替换而非增量</strong>：{@code CustomFieldWriteFacade.replaceValues(...)}
 * 的签名是 {@code Map<Long, String>}（M04 已交付）。<strong>未出现在 {@code values} 里的
 * 字段会被清空</strong>——前端必须先 GET 再改，不能只提交要改的字段。
 * 这条语义必须在契约里写明，否则前端会只提交改动的字段，导致其它字段被静默清空。
 *
 * <p><strong>但 {@code values} 为空表示「不修改」</strong>（2026-10-28 修正）：
 * {@code null} / {@code {}} 不写库、不推进版本、不触发必填校验。原先把它当作
 * 「清空全部」，会绕过必填并删光取值。要清空某个字段，提交该字段的空白值。
 *
 * @param values  字段标识 → 取值；{@code null} 或空表示不修改
 * @param version 乐观锁版本（自定义字段的写入也走需求的 {@code version}）
 */
public record ReplaceRequirementCustomFieldValuesCommand(
        Map<Long, String> values,
        Long version) {
}
