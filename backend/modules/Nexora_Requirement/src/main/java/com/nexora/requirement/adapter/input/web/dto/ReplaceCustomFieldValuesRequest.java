package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.command.ReplaceRequirementCustomFieldValuesCommand;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

/**
 * 替换需求自定义字段取值请求（<strong>整体替换</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §8.2。
 *
 * <p><strong>「整体替换」必须在文档里写明</strong>（契约 §8.2）：
 * <strong>未出现在 {@code values} 里的字段会被清空</strong>——
 * 前端必须先 GET 再改，不能只提交要改的字段。否则「我只改了一个字段」
 * 与「其它字段被静默清空」会同时成立。
 *
 * <p>这个语义来自 M04 的 {@code CustomFieldWriteFacade.replaceValues} 签名
 * （{@code Map<Long, String>}，整体替换），本模块不自己实现增量合并——
 * 那会让「谁是取值的权威」变成两个答案。
 *
 * <p><strong>{@code values} 为空不是「清空全部」</strong>（2026-10-28 修正）：
 * {@code null} / {@code {}} 表示本次不提交取值，不写库也不推进版本。
 * 要清空某个字段，提交该字段的空白值，它照常受必填与类型校验约束。
 *
 * @param values  字段标识 → 取值（字符串键）；{@code null} 或空表示不修改
 * @param version 乐观锁版本，必填
 */
public record ReplaceCustomFieldValuesRequest(
        Map<String, String> values,
        @NotNull(message = "写入自定义字段必须提供 version（乐观锁）")
        Long version) {

    /**
     * 转成应用层命令。
     *
     * @param fieldValues 已解析的字段取值（字符串键 → 数字键）
     * @return 替换命令
     */
    public ReplaceRequirementCustomFieldValuesCommand toCommand(Map<Long, String> fieldValues) {
        return new ReplaceRequirementCustomFieldValuesCommand(fieldValues, version);
    }
}
